// Duo Native VPN Core (libduovpn.so) — v0.8.4.1
//   1) SOCKS5 + HTTP CONNECT прокси на 127.0.0.1:10808 с DPI-desync;
//   2) Telegram Multi-Port Failover: неблокирующий connect 80 → 5222 → 8888 → 443
//      (операторы режут SYN к DC 149.154./91.108. на 443 до 75 с — таймаут 1.2 с/порт);
//   3) TUN: дроп QUIC (UDP 443), DNS Relay через защищённый сокет на 8.8.8.8:53
//      (IP/UDP чексуммы считаются и хранятся в native-домене — иначе ядро отбрасывает ответ);
//   4) TUN: TCP NAT Session Engine — свой SYN→SYN-ACK, нарезка ответов ≤ MSS (1240 при
//      tun MTU 1280), первый полёт через apply_desync, окно клиента, FIN/RST, idle-ротация.
//
// Отличия от кода спеки v0.8.4.1 (исправленные баги):
//   - IP-чексумма в DNS-ответе хранилась big-endian представлением native-результата
//     (байты реверсировались → ядро рвало пакет) — теперь memcpy native-значения;
//   - HTTP CONNECT ветка и send_all/проверки границ из v0.8.4 сохранены (спека их затирала,
//     системный Android-прокси шлёт HTTP, а не SOCKS5);
//   - select в прокси-пайпе с 15-с таймаутом (спека с NULL — поток не просыпался бы на stop);
//   - stopTunnel не удаляет GlobalRef (отсоединённые потоки ещё зовут protect() — UAF);
//   - TCP NAT Engine (root cause #2) добавлен — в коде спеки его не было;
//   - VLA в DNS-ответе заменён на фиксированный буфер + отсечка ответов > MTU.
#include <jni.h>
#include <string.h>
#include <stdio.h>
#include <stdlib.h>
#include <unistd.h>
#include <pthread.h>
#include <fcntl.h>
#include <errno.h>
#include <time.h>
#include <sys/socket.h>
#include <sys/types.h>
#include <sys/select.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <netinet/ip.h>
#include <netdb.h>
#include <arpa/inet.h>
#include <android/log.h>

#define TAG "DuoVpnNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

#define PROXY_PORT 10808
#define BUFFER_SIZE 32768

// --- TCP NAT engine ---
#define MAX_TCP_SESSIONS 64
#define TCP_SLICE_MSS 1240        // tun MTU 1280 − 20 (IP) − 20 (TCP)
#define TCP_PEND_MAX 8192         // буфер данных, пришедших до готовности connect()
#define TCP_IDLE_TIMEOUT_MS 90000 // ротация мёртвых сессий
#define TG_CONNECT_TIMEOUT_MS 1200
#define STD_CONNECT_TIMEOUT_MS 3500

static JavaVM *g_jvm = NULL;
static jobject g_vpn_service_obj = NULL;
static jmethodID g_protect_method = NULL;

static volatile int g_is_running = 0;
static int g_tun_fd = -1;
static int g_strategy = 0; // 0 = OOB_URGENT_DESYNC, 1 = TLS_RECORD_SPLIT, 2 = TCP_SPLIT
static int g_server_sock = -1;
static pthread_t g_server_thread;
static pthread_t g_tun_thread;

static void duo_dispatch_tcp(unsigned char *pkt, ssize_t n);
static int64_t now_ms(void);

// ------------------------------------------------------------ live stats & journal (v0.8.4.2)
// Счётчики живут в native и экспортируются в Kotlin строкой через nativeStats(),
// журнал соединений — через nativeJournal(). Пишутся из потоков движка (tun-pump,
// SOCKS worker'ы), читаются из JNI: relaxed-атомики для счётчиков, мьютекс — для журнала
// (записи только при закрытии соединения, поток редкий).

typedef struct {
    int64_t tun_rx_pkts, tun_rx_bytes;   // прочитано из tun0
    int64_t tun_tx_pkts, tun_tx_bytes;   // записано в tun0 (сегменты, RST, DNS-ответы)
    int64_t tcp_created;                 // созданных TCP-сессий из tun0
    int64_t tcp_active, tcp_active_peak; // живых сейчас / пик
    int64_t tcp_fin, tcp_rst, tcp_cfail, tcp_idle; // закрыто по причинам
    int64_t dns_seen, dns_relayed, dns_errors;     // DNS через релей
    int64_t quic_dropped;                // дропнуто UDP:443 (QUIC)
    int64_t socks_clients, socks_ok, socks_fail;   // SOCKS/HTTP-клиенты прокси
    int64_t tg_sessions;                 // цели в диапазонах/доменах Telegram
    int64_t tg_tried[4], tg_ok[4];       // TG-failover: 80, 5222, 8888, 443
    int64_t tg_last_errno;               // последняя причина отказа connect
    int64_t desync_applied;              // применений DPI-desync первого полёта
    int64_t socks_up_bytes, socks_down_bytes; // байты через SOCKS-пайп
} DuoStats;
static DuoStats g_stats;

#define STAT_ADD(field, n) __atomic_add_fetch(&g_stats.field, (int64_t)(n), __ATOMIC_RELAXED)
#define STAT_SET(field, v) __atomic_store_n(&g_stats.field, (int64_t)(v), __ATOMIC_RELAXED)
#define STAT_GET(field) __atomic_load_n(&g_stats.field, __ATOMIC_RELAXED)

// Причины закрытия соединения в журнале
enum { JR_FIN = 0, JR_RST, JR_CONNECT_FAIL, JR_IDLE, JR_STOP, JR_SOCKS_OK, JR_SOCKS_FAIL };

#define DUO_JOURNAL_MAX 200
typedef struct {
    int64_t ts_ms;        // CLOCK_MONOTONIC (Kotlin пересчитывает в wall-time)
    uint32_t dst_ip;      // network order; 0 — цель была доменом (SOCKS ATYP=03)
    uint16_t dst_port;
    uint8_t origin;       // 0 = tun-TCP-сессия, 1 = SOCKS/HTTP-клиент
    uint8_t reason;       // JR_*
    int32_t connect_errno;
    uint32_t ports_mask;  // пройденные порты: бит0=80,1=5222,2=8888,3=443,4=одиночный
    int64_t bytes_up, bytes_down;
    char host[64];        // домен/адрес цели (SOCKS), иначе пусто
} DuoJournalEntry;
static DuoJournalEntry g_journal[DUO_JOURNAL_MAX];
static int g_journal_pos = 0;
static int g_journal_count = 0;
static pthread_mutex_t g_journal_lock = PTHREAD_MUTEX_INITIALIZER;

static void journal_record(uint8_t origin, uint32_t dst_ip, uint16_t dst_port,
                           const char *host, uint8_t reason, int conn_errno,
                           uint32_t ports_mask, int64_t up, int64_t down) {
    pthread_mutex_lock(&g_journal_lock);
    DuoJournalEntry *e = &g_journal[g_journal_pos];
    e->ts_ms = now_ms();
    e->dst_ip = dst_ip;
    e->dst_port = dst_port;
    e->origin = origin;
    e->reason = reason;
    e->connect_errno = conn_errno;
    e->ports_mask = ports_mask;
    e->bytes_up = up;
    e->bytes_down = down;
    if (host != NULL) {
        snprintf(e->host, sizeof(e->host), "%s", host);
    } else {
        e->host[0] = '\0';
    }
    g_journal_pos = (g_journal_pos + 1) % DUO_JOURNAL_MAX;
    if (g_journal_count < DUO_JOURNAL_MAX) g_journal_count++;
    pthread_mutex_unlock(&g_journal_lock);
}

static void protect_socket(int fd) {
    if (!g_jvm || !g_vpn_service_obj || !g_protect_method) return;
    JNIEnv *env = NULL;
    int attached = 0;
    if ((*g_jvm)->GetEnv(g_jvm, (void **)&env, JNI_VERSION_1_6) != JNI_OK) {
        if ((*g_jvm)->AttachCurrentThread(g_jvm, &env, NULL) == 0) {
            attached = 1;
        } else {
            return;
        }
    }
    (*env)->CallBooleanMethod(env, g_vpn_service_obj, g_protect_method, (jint)fd);
    if (attached) {
        (*g_jvm)->DetachCurrentThread(g_jvm);
    }
}

// ------------------------------------------------------------ чексуммы (RFC 1071)

/** Сумма 16-бит слов в native-домене (парные байты памяти читаются как uint16_t). */
static uint32_t sum_native(const void *buf, size_t len) {
    uint32_t sum = 0;
    const uint16_t *p = (const uint16_t *)buf;
    while (len > 1) {
        sum += *p++;
        len -= 2;
    }
    if (len == 1) {
        sum += *(const uint8_t *)p;
    }
    return sum;
}

static uint16_t fold_csum(uint32_t sum) {
    while (sum >> 16) {
        sum = (sum & 0xFFFF) + (sum >> 16);
    }
    return (uint16_t)~sum;
}

/** Чексумма блока: складывать native-словами, ХРАНИТЬ memcpy-ом (не сдвигами!). */
static uint16_t compute_checksum(const void *buf, size_t len) {
    return fold_csum(sum_native(buf, len));
}

/** TCP-чексумма с псевдозаголовком RFC 793 (src, dst, 0, 6, tcp_len). */
static uint16_t tcp_checksum(uint32_t src, uint32_t dst, const void *tcp, size_t tcp_len) {
    uint8_t pseudo[12];
    memcpy(pseudo, &src, 4);
    memcpy(pseudo + 4, &dst, 4);
    pseudo[8] = 0;
    pseudo[9] = 6;
    pseudo[10] = (uint8_t)(tcp_len >> 8);
    pseudo[11] = (uint8_t)(tcp_len & 0xFF);
    return fold_csum(sum_native(pseudo, 12) + sum_native(tcp, tcp_len));
}

// ------------------------------------------------------------ сокеты прокси

/** Полная отправка: частичный send() рвёт SOCKS5/HTTP-протокол. */
static int send_all(int fd, const void *data, size_t len) {
    const unsigned char *p = (const unsigned char *)data;
    size_t off = 0;
    while (off < len) {
        ssize_t n = send(fd, p + off, len - off, 0);
        if (n <= 0) return -1;
        off += (size_t)n;
    }
    return 0;
}

/** Неблокирующий connect с жёстким таймаутом (спека): 0 — успех, -1 — провал/таймаут. */
static int connect_with_timeout(int sock, struct sockaddr *addr, socklen_t len, int timeout_ms) {
    int flags = fcntl(sock, F_GETFL, 0);
    fcntl(sock, F_SETFL, flags | O_NONBLOCK);

    int res = connect(sock, addr, len);
    if (res < 0) {
        if (errno == EINPROGRESS) {
            fd_set wfds;
            FD_ZERO(&wfds);
            FD_SET(sock, &wfds);
            struct timeval tv;
            tv.tv_sec = timeout_ms / 1000;
            tv.tv_usec = (timeout_ms % 1000) * 1000;
            res = select(sock + 1, NULL, &wfds, NULL, &tv);
            if (res > 0) {
                int err = 0;
                socklen_t elen = sizeof(err);
                getsockopt(sock, SOL_SOCKET, SO_ERROR, &err, &elen);
                if (err == 0) {
                    fcntl(sock, F_SETFL, flags);
                    return 0; // Success
                }
            }
        }
        fcntl(sock, F_SETFL, flags);
        return -1;
    }
    fcntl(sock, F_SETFL, flags);
    return 0;
}

/** DNS-имя или IP-литерал → защищённый TCP-сокет с таймаутом; -1 — не удалось. */
static int connect_standard(const char *host, int port, int timeout_ms) {
    char port_str[16];
    snprintf(port_str, sizeof(port_str), "%d", port);

    struct addrinfo hints;
    struct addrinfo *res = NULL;
    memset(&hints, 0, sizeof(hints));
    hints.ai_family = AF_INET;
    hints.ai_socktype = SOCK_STREAM;
    if (getaddrinfo(host, port_str, &hints, &res) != 0 || res == NULL) {
        LOGE("resolve failed: %s:%d", host, port);
        return -1;
    }

    int fd = socket(res->ai_family, res->ai_socktype, res->ai_protocol);
    if (fd < 0) {
        freeaddrinfo(res);
        return -1;
    }
    protect_socket(fd);
    int flag = 1;
    setsockopt(fd, IPPROTO_TCP, TCP_NODELAY, (char *)&flag, sizeof(int));
    int rc = connect_with_timeout(fd, res->ai_addr, res->ai_addrlen, timeout_ms);
    freeaddrinfo(res);
    if (rc == 0) return fd;
    close(fd);
    return -1;
}

/** Префикс IP-адреса Telegram DC (для строковых адресов SOCKS5). */
static int is_tg_dc_str(const char *ip) {
    return strncmp(ip, "149.154.", 8) == 0 || strncmp(ip, "91.108.", 7) == 0;
}

/** Цель Telegram: IP-диапазоны DC либо домены (SOCKS ATYP=03). */
static int is_tg_dest(const char *host, int port) {
    if (is_tg_dc_str(host)) return 1;
    static const char *suffixes[] = {
        ".telegram.org", ".t.me", ".telegra.ph", ".tdesktop.com", NULL,
    };
    size_t hl = strlen(host);
    for (int i = 0; suffixes[i] != NULL; i++) {
        size_t sl = strlen(suffixes[i]);
        if (hl > sl && strcmp(host + hl - sl, suffixes[i]) == 0) return 1;
    }
    (void)port;
    return 0;
}

/**
 * Открыть удалённый сокет под SOCKS5-цель: для Telegram DC:443 — multi-port
 * failover 80 → 5222 → 8888 → 443 (неблокирующе, 1.2 с на порт), иначе standard.
 */
static int open_remote_socks(const char *dest_ip, int dest_port) {
    if (is_tg_dc_str(dest_ip) && dest_port == 443) {
        int tg_ports[] = {80, 5222, 8888, 443};
        for (int i = 0; i < 4; i++) {
            STAT_ADD(tg_tried[i], 1);
            int fd = socket(AF_INET, SOCK_STREAM, 0);
            if (fd < 0) continue;
            protect_socket(fd);
            int flag = 1;
            setsockopt(fd, IPPROTO_TCP, TCP_NODELAY, (char *)&flag, sizeof(int));

            struct sockaddr_in a;
            memset(&a, 0, sizeof(a));
            a.sin_family = AF_INET;
            a.sin_port = htons((uint16_t)tg_ports[i]);
            if (inet_pton(AF_INET, dest_ip, &a.sin_addr) != 1) {
                close(fd);
                continue;
            }
            if (connect_with_timeout(fd, (struct sockaddr *)&a, sizeof(a), TG_CONNECT_TIMEOUT_MS) == 0) {
                STAT_ADD(tg_ok[i], 1);
                LOGI("Connected to Telegram DC %s on fallback port %d", dest_ip, tg_ports[i]);
                return fd;
            }
            STAT_SET(tg_last_errno, errno);
            close(fd);
        }
        LOGW("Telegram DC %s: all failover ports exhausted", dest_ip);
        return -1;
    }
    return connect_standard(dest_ip, dest_port, STD_CONNECT_TIMEOUT_MS);
}

// ------------------------------------------------------------ DPI desync

static void apply_desync(int sock, const unsigned char *buf, size_t len) {
    STAT_ADD(desync_applied, 1);
    if (len > 5 && buf[0] == 0x16 && buf[1] == 0x03) { // TLS ClientHello
        if (g_strategy == 0) { // OOB Urgent Desync
            size_t split = len > 64 ? 32 : len / 2;
            if (split < 2) split = 2;
            send_all(sock, buf, split);
            send(sock, "\xFF", 1, MSG_OOB);
            usleep(10000); // 10ms
            send_all(sock, buf + split, len - split);
            return;
        } else if (g_strategy == 1) { // TLS Record Split
            size_t split = len > 5 ? 5 : 2;
            send_all(sock, buf, split);
            usleep(5000); // 5ms
            send_all(sock, buf + split, len - split);
            return;
        }
    }
    // MTProto / Generic 2-byte desync split
    size_t split = len > 2 ? 2 : len;
    send_all(sock, buf, split);
    if (len > split) {
        usleep(10000);
        send_all(sock, buf + split, len - split);
    }
}

// ------------------------------------------------------------ SOCKS5 / HTTP CONNECT прокси

typedef struct {
    int client_fd;
} client_ctx_t;

/** Двунаправленный пайп «клиент ↔ удалённый»; таймаут не рвёт простаивающее соединение.
 *  [up]/[down] — накопленные байты (для журнала соединений). */
static void pipe_fds(int client_fd, int remote_fd, int64_t *up, int64_t *down) {
    unsigned char buf[BUFFER_SIZE];
    fd_set fds;
    while (g_is_running) {
        FD_ZERO(&fds);
        FD_SET(client_fd, &fds);
        FD_SET(remote_fd, &fds);
        int max_fd = (client_fd > remote_fd ? client_fd : remote_fd) + 1;

        struct timeval tv = { .tv_sec = 15, .tv_usec = 0 };
        int sel = select(max_fd, &fds, NULL, NULL, &tv);
        if (sel < 0) break;
        if (sel == 0) continue; // простой — ждём дальше, проверяем g_is_running

        ssize_t n;
        if (FD_ISSET(client_fd, &fds)) {
            n = recv(client_fd, buf, BUFFER_SIZE, 0);
            if (n <= 0) break;
            *up += n;
            if (send_all(remote_fd, buf, (size_t)n) < 0) break;
        }
        if (FD_ISSET(remote_fd, &fds)) {
            n = recv(remote_fd, buf, BUFFER_SIZE, 0);
            if (n <= 0) break;
            *down += n;
            if (send_all(client_fd, buf, (size_t)n) < 0) break;
        }
    }
}

/**
 * Разбор строки «CONNECT host:port HTTP/1.1» из накопленных байтов [0, hl).
 * 1 — успех, 0 — строка ещё не completa, -1 — ошибка.
 */
static int parse_connect_line(const unsigned char *buf, size_t hl,
                              char *dest_ip, size_t dest_ip_size, int *dest_port) {
    size_t le = 0;
    int found = 0;
    for (le = 0; le + 1 < hl; le++) {
        if (buf[le] == '\r' && buf[le + 1] == '\n') {
            found = 1;
            break;
        }
    }
    if (!found || le >= dest_ip_size) return 0;

    char line[512];
    if (le >= sizeof(line)) return -1;
    memcpy(line, buf, le);
    line[le] = '\0';

    char method[8];
    char hostport[256];
    if (sscanf(line, "%7s %255s", method, hostport) != 2 || strcmp(method, "CONNECT") != 0) {
        return -1;
    }
    char *colon = strrchr(hostport, ':');
    if (colon == NULL) return -1;
    *colon = '\0';
    int port = atoi(colon + 1);
    if (hostport[0] == '\0' || port <= 0 || port > 65535) return -1;

    snprintf(dest_ip, dest_ip_size, "%s", hostport);
    *dest_port = port;
    return 1;
}

static int headers_complete(const unsigned char *buf, size_t hl) {
    for (size_t i = 0; i + 3 < hl; i++) {
        if (buf[i] == '\r' && buf[i + 1] == '\n' && buf[i + 2] == '\r' && buf[i + 3] == '\n') {
            return 1;
        }
    }
    return 0;
}

static void *client_worker(void *arg) {
    client_ctx_t *ctx = (client_ctx_t *)arg;
    int client_fd = ctx->client_fd;
    free(ctx);
    STAT_ADD(socks_clients, 1);

    unsigned char buf[BUFFER_SIZE];
    ssize_t n = recv(client_fd, buf, BUFFER_SIZE, 0);
    if (n <= 0) {
        close(client_fd);
        return NULL;
    }

    char dest_ip[256] = {0};
    int dest_port = 0;
    int is_http = 0;

    if (buf[0] == 0x05) {
        // 1. SOCKS5 Negotiation (RFC 1928)
        if (send_all(client_fd, "\x05\x00", 2) < 0) { // No Auth
            close(client_fd);
            return NULL;
        }

        n = recv(client_fd, buf, BUFFER_SIZE, 0);
        if (n < 4 || buf[1] != 0x01) { // CONNECT only
            close(client_fd);
            return NULL;
        }

        if (buf[3] == 0x01) { // IPv4
            if (n < 10) {
                close(client_fd);
                return NULL;
            }
            snprintf(dest_ip, sizeof(dest_ip), "%d.%d.%d.%d", buf[4], buf[5], buf[6], buf[7]);
            dest_port = (buf[8] << 8) | buf[9];
        } else if (buf[3] == 0x03) { // Domain
            int dlen = buf[4];
            if (dlen <= 0 || n < 5 + dlen + 2) {
                close(client_fd);
                return NULL;
            }
            memcpy(dest_ip, buf + 5, (size_t)dlen);
            dest_ip[dlen] = '\0';
            dest_port = (buf[5 + dlen] << 8) | buf[6 + dlen];
        } else {
            close(client_fd);
            return NULL;
        }
    } else if (n >= 8 && memcmp(buf, "CONNECT ", 8) == 0) {
        // 1b. HTTP CONNECT — системный Android-прокси (setHttpProxy) шлёт HTTP, не SOCKS5
        is_http = 1;
        size_t hl = (size_t)n;
        int parsed = 0;
        for (int guard = 0; guard < 8 && !parsed; guard++) {
            int rc = parse_connect_line(buf, hl, dest_ip, sizeof(dest_ip), &dest_port);
            if (rc < 0) {
                close(client_fd);
                return NULL;
            }
            if (rc == 1) {
                parsed = 1;
                break;
            }
            if (hl >= sizeof(buf) - 1) break;
            n = recv(client_fd, buf + hl, sizeof(buf) - 1 - hl, 0);
            if (n <= 0) {
                close(client_fd);
                return NULL;
            }
            hl += (size_t)n;
        }
        if (!parsed) {
            close(client_fd);
            return NULL;
        }
        // Дожидаемся конца заголовков — их нельзя проксировать в TLS-сокет
        for (int guard = 0; guard < 8 && !headers_complete(buf, hl); guard++) {
            if (hl >= sizeof(buf) - 1) break;
            n = recv(client_fd, buf + hl, sizeof(buf) - 1 - hl, 0);
            if (n <= 0) {
                close(client_fd);
                return NULL;
            }
            hl += (size_t)n;
        }
    } else {
        close(client_fd);
        return NULL;
    }

    // 2. Connect to remote target (protect → не уйти обратно в tun0)
    //    SOCKS5 → multi-port failover для Telegram DC; HTTP CONNECT → standard.
    int tg_dest = is_tg_dest(dest_ip, dest_port);
    if (tg_dest) STAT_ADD(tg_sessions, 1);
    int remote_fd = is_http ? connect_standard(dest_ip, dest_port, STD_CONNECT_TIMEOUT_MS)
                            : open_remote_socks(dest_ip, dest_port);
    if (remote_fd < 0) {
        int conn_err = errno;
        STAT_ADD(socks_fail, 1);
        journal_record(1, 0, (uint16_t)dest_port, dest_ip, JR_SOCKS_FAIL, conn_err, 0, 0, 0);
        if (is_http) {
            send_all(client_fd, "HTTP/1.1 502 Bad Gateway\r\n\r\n", 28);
        } else {
            send_all(client_fd, "\x05\x05\x00\x01\x00\x00\x00\x00\x00\x00", 10); // Refused
        }
        close(client_fd);
        return NULL;
    }
    STAT_ADD(socks_ok, 1);

    // Reply Success
    if (is_http) {
        send_all(client_fd, "HTTP/1.1 200 Connection Established\r\n\r\n", 39);
    } else {
        send_all(client_fd, "\x05\x00\x00\x01\x00\x00\x00\x00\x10\x00", 10);
    }

    // First Payload from client -> Apply DPI Desync
    n = recv(client_fd, buf, BUFFER_SIZE, 0);
    if (n > 0) {
        apply_desync(remote_fd, buf, (size_t)n);
    }

    int64_t up = (n > 0) ? n : 0;
    int64_t down = 0;
    pipe_fds(client_fd, remote_fd, &up, &down);
    STAT_ADD(socks_up_bytes, up);
    STAT_ADD(socks_down_bytes, down);
    journal_record(1, 0, (uint16_t)dest_port, dest_ip, JR_SOCKS_OK, 0, 0, up, down);
    close(remote_fd);
    close(client_fd);
    return NULL;
}

static void *proxy_server_thread(void *arg) {
    (void)arg;
    g_server_sock = socket(AF_INET, SOCK_STREAM, 0);
    if (g_server_sock < 0) return NULL;

    int opt = 1;
    setsockopt(g_server_sock, SOL_SOCKET, SO_REUSEADDR, &opt, sizeof(opt));

    struct sockaddr_in s_addr;
    memset(&s_addr, 0, sizeof(s_addr));
    s_addr.sin_family = AF_INET;
    s_addr.sin_addr.s_addr = inet_addr("127.0.0.1");
    s_addr.sin_port = htons(PROXY_PORT);

    if (bind(g_server_sock, (struct sockaddr *)&s_addr, sizeof(s_addr)) < 0) {
        LOGE("Failed to bind proxy port %d", PROXY_PORT);
        close(g_server_sock);
        g_server_sock = -1;
        return NULL;
    }

    listen(g_server_sock, 128);
    LOGI("Duo SOCKS5 Proxy Listening on 127.0.0.1:%d", PROXY_PORT);

    while (g_is_running) {
        struct sockaddr_in c_addr;
        socklen_t clen = sizeof(c_addr);
        int client_fd = accept(g_server_sock, (struct sockaddr *)&c_addr, &clen);
        if (client_fd < 0) {
            if (!g_is_running) break;
            continue;
        }
        client_ctx_t *ctx = (client_ctx_t *)malloc(sizeof(client_ctx_t));
        if (ctx == NULL) {
            close(client_fd);
            continue;
        }
        ctx->client_fd = client_fd;
        pthread_t t;
        if (pthread_create(&t, NULL, client_worker, ctx) != 0) {
            free(ctx);
            close(client_fd);
            continue;
        }
        pthread_detach(t);
    }
    return NULL;
}

// ------------------------------------------------------------ DNS Relay (TUN → 8.8.8.8)

/**
 * Собрать DNS-ответ-пакет для tun из запроса и ответа апстрима (чистая функция —
 * тестируется без сети). Возвращает длину пакета или 0 (слишком большой / ошибка).
 */
static int build_dns_reply(const unsigned char *req, ssize_t req_len, int ihl,
                           const unsigned char *resp, ssize_t resp_len,
                           unsigned char *out, size_t out_cap) {
    if (resp_len <= 0 || ihl < 20 || req_len < ihl + 8) return 0;
    int total_len = ihl + 8 + (int)resp_len;
    if (total_len > (int)out_cap) return 0; // > MTU — приложение повторит с меньшим EDNS

    memcpy(out, req, (size_t)ihl);
    // Меняем IP местами: src := старый dst, dst := старый src
    memcpy(out + 12, req + 16, 4);
    memcpy(out + 16, req + 12, 4);
    out[2] = (uint8_t)((total_len >> 8) & 0xFF);
    out[3] = (uint8_t)(total_len & 0xFF);
    out[6] = 0; // сбрасываем DF/фрагментацию ответа
    out[7] = 0;
    out[10] = 0;
    out[11] = 0;
    // ВАЖНО: compute_checksum возвращает native-домен — храним memcpy-ом, НЕ сдвигами
    uint16_t ipcsum = compute_checksum(out, (size_t)ihl);
    memcpy(out + 10, &ipcsum, 2);

    // UDP: меняем порты местами, длина, чексумма = 0 (в IPv4 разрешена)
    out[ihl] = req[ihl + 2];
    out[ihl + 1] = req[ihl + 3];
    out[ihl + 2] = req[ihl];
    out[ihl + 3] = req[ihl + 1];
    int udp_len = 8 + (int)resp_len;
    out[ihl + 4] = (uint8_t)((udp_len >> 8) & 0xFF);
    out[ihl + 5] = (uint8_t)(udp_len & 0xFF);
    out[ihl + 6] = 0;
    out[ihl + 7] = 0;

    memcpy(out + ihl + 8, resp, (size_t)resp_len);
    return total_len;
}

static void handle_dns_packet(const unsigned char *pkt, ssize_t len, int ihl) {
    int payload_offset = ihl + 8;
    if (len < payload_offset) return;
    int payload_len = (int)(len - payload_offset);
    if (payload_len <= 0) return;
    STAT_ADD(dns_seen, 1);

    int dns_sock = socket(AF_INET, SOCK_DGRAM, 0);
    if (dns_sock < 0) {
        STAT_ADD(dns_errors, 1);
        return;
    }
    protect_socket(dns_sock);

    struct timeval tv = { .tv_sec = 2, .tv_usec = 0 };
    setsockopt(dns_sock, SOL_SOCKET, SO_RCVTIMEO, (char *)&tv, sizeof(tv));

    struct sockaddr_in upstream;
    memset(&upstream, 0, sizeof(upstream));
    upstream.sin_family = AF_INET;
    upstream.sin_port = htons(53);
    inet_pton(AF_INET, "8.8.8.8", &upstream.sin_addr);

    if (sendto(dns_sock, pkt + payload_offset, (size_t)payload_len, 0,
               (struct sockaddr *)&upstream, sizeof(upstream)) < 0) {
        close(dns_sock);
        STAT_ADD(dns_errors, 1);
        return;
    }

    unsigned char resp_buf[4096];
    socklen_t ulen = sizeof(upstream);
    ssize_t resp_len = recvfrom(dns_sock, resp_buf, sizeof(resp_buf), 0,
                                (struct sockaddr *)&upstream, &ulen);
    close(dns_sock);
    if (resp_len <= 0) {
        STAT_ADD(dns_errors, 1);
        return;
    }

    unsigned char reply[1500];
    int reply_len = build_dns_reply(pkt, len, ihl, resp_buf, resp_len, reply, sizeof(reply));
    if (reply_len > 0 && g_tun_fd >= 0) {
        if (write(g_tun_fd, reply, (size_t)reply_len) < 0) {
            LOGW("DNS relay: tun write failed: %s", strerror(errno));
            STAT_ADD(dns_errors, 1);
        } else {
            STAT_ADD(dns_relayed, 1);
            STAT_ADD(tun_tx_pkts, 1);
            STAT_ADD(tun_tx_bytes, reply_len);
        }
    } else if (reply_len == 0) {
        LOGW("DNS reply dropped (size %zd + %d > MTU)", resp_len, ihl + 8);
        STAT_ADD(dns_errors, 1);
    } else {
        STAT_ADD(dns_errors, 1);
    }
}

// ============================================================ TCP NAT SESSION ENGINE
// Приложения без системного прокси (Cronet, Discord, Chrome) шлют TCP-сегменты
// прямо в tun0: держим свой статус-машину (SYN→SYN-ACK), пишем поток в
// защищённый сокет с desync первого полёта, режем ответ ≤ MSS, окно/FIN/RST.

enum { TS_SYN_RCVD = 0, TS_ESTABLISHED };

typedef struct {
    int active;
    uint32_t cli_ip;   // network order (кто шлёт в tun0)
    uint16_t cli_port; // network order
    uint32_t dst_ip;   // network order
    uint16_t dst_port; // network order

    int state;
    int sock;          // -1 = нет
    int connecting;    // неблокирующий connect в процессе
    int port_idx;      // индекс failover-набора портов
    int64_t connect_deadline_ms;
    int64_t last_ms;

    uint32_t our_seq;     // следующий исходящий seq (host order)
    uint32_t their_seq;   // ожидаемый seq от клиента (host order)
    uint32_t their_ack;   // последний ack от клиента (host order)
    uint32_t their_window;

    int desync_done;
    int sock_eof;      // remote прислал FIN (RFDS исключаем — без спина)
    int fin_from_client;
    int fin_sent;

    unsigned char pend[TCP_PEND_MAX];
    size_t pend_len;

    int last_errno;       // последняя причина отказа connect (для журнала)
    uint32_t ports_mask;  // пройденные порты failover: бит0=80,1=5222,2=8888,3=443,4=одиночный
    int64_t bytes_up, bytes_down;
} TcpSession;

static TcpSession g_sessions[MAX_TCP_SESSIONS];
static uint32_t g_next_isn = 0x1A2B3C4D;
static uint16_t g_ip_id = 1;

static int64_t now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (int64_t)ts.tv_sec * 1000 + ts.tv_nsec / 1000000;
}

static TcpSession *sess_find(uint32_t cip, uint16_t cport, uint32_t dip, uint16_t dport) {
    for (int i = 0; i < MAX_TCP_SESSIONS; i++) {
        TcpSession *s = &g_sessions[i];
        if (s->active && s->cli_ip == cip && s->cli_port == cport &&
            s->dst_ip == dip && s->dst_port == dport) {
            return s;
        }
    }
    return NULL;
}

static TcpSession *sess_alloc(void) {
    for (int i = 0; i < MAX_TCP_SESSIONS; i++) {
        if (!g_sessions[i].active) {
            memset(&g_sessions[i], 0, sizeof(TcpSession));
            g_sessions[i].active = 1;
            g_sessions[i].sock = -1;
            return &g_sessions[i];
        }
    }
    return NULL;
}

/** Освободить сессию и записать закрытие в статистику + журнал ([reason] — JR_*). */
static void sess_free(TcpSession *s, uint8_t reason) {
    if (!s->active) return;
    if (s->sock >= 0) close(s->sock);
    s->sock = -1;
    s->active = 0;
    STAT_ADD(tcp_active, -1);
    switch (reason) {
        case JR_FIN: STAT_ADD(tcp_fin, 1); break;
        case JR_RST: STAT_ADD(tcp_rst, 1); break;
        case JR_CONNECT_FAIL: STAT_ADD(tcp_cfail, 1); break;
        case JR_IDLE: STAT_ADD(tcp_idle, 1); break;
        default: break; // JR_STOP — остановка сервиса, отдельно не считаем
    }
    journal_record(0, s->dst_ip, s->dst_port, NULL, reason, s->last_errno,
                   s->ports_mask, s->bytes_up, s->bytes_down);
}

/** IPv4-пакет TCP в tun0 с корректными IP/TCP-чексуммами (native-хранение). */
static void tun_write_ip_tcp(uint32_t src, uint32_t dst, uint16_t sport, uint16_t dport,
                             uint32_t seq, uint32_t ack, uint8_t flags,
                             const void *payload, size_t plen) {
    if (g_tun_fd < 0 || plen > TCP_SLICE_MSS) return;
    unsigned char pkt[40 + TCP_SLICE_MSS];
    size_t total = 40 + plen;
    memset(pkt, 0, 40);

    pkt[0] = 0x45;
    pkt[2] = (uint8_t)((total >> 8) & 0xFF);
    pkt[3] = (uint8_t)(total & 0xFF);
    pkt[4] = (uint8_t)((g_ip_id >> 8) & 0xFF);
    pkt[5] = (uint8_t)(g_ip_id & 0xFF);
    g_ip_id++;
    pkt[6] = 0x40; // DF — пакеты ≤ MTU, фрагментация не нужна
    pkt[8] = 64;   // TTL
    pkt[9] = 6;    // TCP
    memcpy(pkt + 12, &src, 4);
    memcpy(pkt + 16, &dst, 4);

    unsigned char *t = pkt + 20;
    t[0] = (uint8_t)(sport >> 8);
    t[1] = (uint8_t)(sport & 0xFF);
    t[2] = (uint8_t)(dport >> 8);
    t[3] = (uint8_t)(dport & 0xFF);
    uint32_t seq_n = htonl(seq);
    uint32_t ack_n = htonl(ack);
    memcpy(t + 4, &seq_n, 4);
    memcpy(t + 8, &ack_n, 4);
    t[12] = 0x50; // data offset = 20 байт (без опций)
    t[13] = flags;
    t[14] = 0xFF;
    t[15] = 0xFF; // window 65535 (масштабирование не предлагали — значение сырое)
    if (plen > 0 && payload != NULL) memcpy(t + 20, payload, plen);

    uint16_t ipcs = compute_checksum(pkt, 20);
    memcpy(pkt + 10, &ipcs, 2);
    uint16_t tcpcs = tcp_checksum(src, dst, t, 20 + plen);
    memcpy(t + 16, &tcpcs, 2);

    if (write(g_tun_fd, pkt, total) < 0) {
        LOGW("tun write failed: %s", strerror(errno));
    } else {
        STAT_ADD(tun_tx_pkts, 1);
        STAT_ADD(tun_tx_bytes, total);
    }
}

static void sess_send_ack(TcpSession *s) {
    tun_write_ip_tcp(s->dst_ip, s->cli_ip, s->dst_port, s->cli_port,
                     s->our_seq, s->their_seq, 0x10 /*ACK*/, NULL, 0);
}

static void sess_send_rst(TcpSession *s) {
    tun_write_ip_tcp(s->dst_ip, s->cli_ip, s->dst_port, s->cli_port,
                     s->our_seq, s->their_seq, 0x14 /*RST|ACK*/, NULL, 0);
}

static void sess_send_synack(TcpSession *s) {
    tun_write_ip_tcp(s->dst_ip, s->cli_ip, s->dst_port, s->cli_port,
                     s->our_seq, s->their_seq, 0x12 /*SYN|ACK*/, NULL, 0);
    s->our_seq++; // SYN занимает один seq
}

/** Telegram DC:443 → набор портов failover; иначе NULL (один порт). */
static int tg_port_list(uint32_t dst_ip_n, uint16_t dst_port_n, const int **ports) {
    static const int tg_ports[] = {80, 5222, 8888, 443};
    uint32_t ip = ntohl(dst_ip_n);
    uint8_t b1 = (uint8_t)(ip >> 24);
    uint8_t b2 = (uint8_t)(ip >> 16);
    if ((b1 == 149 && b2 == 154) || (b1 == 91 && b2 == 108)) {
        if (dst_port_n == 443) { // порт передаётся в host-порядке (как в TcpSession)
            *ports = tg_ports;
            return 4;
        }
    }
    *ports = NULL;
    return 0;
}

static void session_begin_connect(TcpSession *s);

/** Провал текущего порта → следующий из failover-набора или RST клиенту. */
static void session_fail_next_port(TcpSession *s) {
    if (s->sock >= 0) {
        close(s->sock);
        s->sock = -1;
    }
    s->port_idx++;
    LOGW("port fail → idx now %d", s->port_idx);
    session_begin_connect(s); // сам RST-нет, если порты кончились
}

static void session_begin_connect(TcpSession *s) {
    const int *tg_ports = NULL;
    int n_tg = tg_port_list(s->dst_ip, s->dst_port, &tg_ports);
    int port;
    int timeout_ms;
    if (n_tg > 0) {
        if (s->port_idx >= n_tg) {
            sess_send_rst(s);
            sess_free(s, JR_CONNECT_FAIL);
            return;
        }
        port = tg_ports[s->port_idx];
        timeout_ms = TG_CONNECT_TIMEOUT_MS;
    } else {
        if (s->port_idx > 0) {
            sess_send_rst(s);
            sess_free(s, JR_CONNECT_FAIL);
            return;
        }
        port = s->dst_port; // уже host-порядок (как извлечён из пакета)
        timeout_ms = STD_CONNECT_TIMEOUT_MS;
    }
    s->ports_mask |= (n_tg > 0) ? (1u << s->port_idx) : (1u << 4); // что пробовали

    int fd = socket(AF_INET, SOCK_STREAM, 0);
    if (fd < 0) {
        s->last_errno = errno;
        session_fail_next_port(s);
        return;
    }
    protect_socket(fd);
    int flag = 1;
    setsockopt(fd, IPPROTO_TCP, TCP_NODELAY, (char *)&flag, sizeof(int));

    struct sockaddr_in a;
    memset(&a, 0, sizeof(a));
    a.sin_family = AF_INET;
    a.sin_port = htons((uint16_t)port);
    a.sin_addr.s_addr = s->dst_ip;

    int flags = fcntl(fd, F_GETFL, 0);
    fcntl(fd, F_SETFL, flags | O_NONBLOCK);
    int rc = connect(fd, (struct sockaddr *)&a, sizeof(a));
    if (rc == 0) {
        fcntl(fd, F_SETFL, flags);
        s->sock = fd;
        s->connecting = 0;
        s->last_ms = now_ms();
        LOGI("TCP session connected immediately to %s:%d", inet_ntoa(a.sin_addr), port);
        // flush буфера первого полёта
        if (s->pend_len > 0) {
            apply_desync(s->sock, s->pend, s->pend_len);
            s->desync_done = 1;
            s->pend_len = 0;
        }
        if (s->fin_from_client) shutdown(s->sock, SHUT_WR);
    } else if (errno == EINPROGRESS) {
        s->sock = fd;
        s->connecting = 1;
        s->connect_deadline_ms = now_ms() + timeout_ms;
    } else {
        close(fd);
        session_fail_next_port(s);
    }
}

/** Сокет в connect() стал доступен: успех → флаш буфера; ошибка → следующий порт. */
static void session_on_writable(TcpSession *s) {
    int err = 0;
    socklen_t elen = sizeof(err);
    getsockopt(s->sock, SOL_SOCKET, SO_ERROR, &err, &elen);
    if (err == 0) {
        int fl = fcntl(s->sock, F_GETFL, 0);
        fcntl(s->sock, F_SETFL, fl & ~O_NONBLOCK); // снова blocking для pump
        s->connecting = 0;
        s->last_ms = now_ms();
        if (s->pend_len > 0) {
            apply_desync(s->sock, s->pend, s->pend_len);
            s->desync_done = 1;
            s->pend_len = 0;
        }
        if (s->fin_from_client) shutdown(s->sock, SHUT_WR);
    } else {
        s->last_errno = err;
        LOGE("session connect failed (SO_ERROR=%d) → next port (idx %d)", err, s->port_idx);
        session_fail_next_port(s);
    }
}

/** Сокет remote готов к чтению → нарезка ответа по MSS в tun0. */
static void handle_sess_socket_read(TcpSession *s) {
    if (s->state != TS_ESTABLISHED) return; // хэндшейк с клиентом ещё не завершён
    // Не читаем больше, чем подтверждённое окно клиента (иначе потеряем байты)
    uint32_t inflight = s->our_seq - s->their_ack;
    uint32_t allowed = (s->their_window >= inflight) ? (s->their_window - inflight) : 0;
    size_t max_read = allowed;
    if (max_read > BUFFER_SIZE) max_read = BUFFER_SIZE;
    if (max_read == 0) return; // ждём window update (он придёт через tun → rfds)

    unsigned char buf[BUFFER_SIZE];
    ssize_t r = recv(s->sock, buf, max_read, 0);
    if (r > 0) {
        s->bytes_down += (int64_t)r;
        size_t off = 0;
        while (off < (size_t)r) {
            size_t chunk = (size_t)r - off;
            if (chunk > TCP_SLICE_MSS) chunk = TCP_SLICE_MSS;
            tun_write_ip_tcp(s->dst_ip, s->cli_ip, s->dst_port, s->cli_port,
                             s->our_seq, s->their_seq, 0x18 /*PSH|ACK*/, buf + off, chunk);
            s->our_seq += (uint32_t)chunk;
            off += chunk;
        }
        s->last_ms = now_ms();
    } else if (r == 0) {
        // remote закрыл чтение → наш FIN
        s->sock_eof = 1;
        if (!s->fin_sent) {
            tun_write_ip_tcp(s->dst_ip, s->cli_ip, s->dst_port, s->cli_port,
                             s->our_seq, s->their_seq, 0x11 /*FIN|ACK*/, NULL, 0);
            s->our_seq++;
            s->fin_sent = 1;
        }
        if (s->fin_from_client) sess_free(s, JR_FIN);
    } else {
        if (errno == EAGAIN || errno == EWOULDBLOCK) return;
        sess_send_rst(s);
        sess_free(s, JR_RST);
    }
}

/** Один шаг event loop: tun-пакеты + сокеты сессий + таймауты. */
static void pump_tcp_once(int timeout_ms) {
    if (g_tun_fd < 0 || !g_is_running) return;

    fd_set rfds, wfds;
    FD_ZERO(&rfds);
    FD_ZERO(&wfds);
    FD_SET(g_tun_fd, &rfds);
    int maxfd = g_tun_fd;

    // Снимок fd сессий (dispatch может освободить сессии — сверяем по индексу после select)
    int snap_fd[MAX_TCP_SESSIONS];
    int snap_connecting[MAX_TCP_SESSIONS];
    for (int i = 0; i < MAX_TCP_SESSIONS; i++) {
        snap_fd[i] = -1;
        snap_connecting[i] = 0;
        TcpSession *s = &g_sessions[i];
        if (!s->active || s->sock < 0) continue;
        if (s->connecting) {
            FD_SET(s->sock, &wfds);
            if (s->sock > maxfd) maxfd = s->sock;
            snap_fd[i] = s->sock;
            snap_connecting[i] = 1;
        } else if (!s->sock_eof && s->state == TS_ESTABLISHED) {
            uint32_t inflight = s->our_seq - s->their_ack;
            uint32_t allowed = (s->their_window >= inflight) ? (s->their_window - inflight) : 0;
            if (allowed > 0) {
                FD_SET(s->sock, &rfds);
                if (s->sock > maxfd) maxfd = s->sock;
                snap_fd[i] = s->sock;
            }
        }
    }

    struct timeval tv;
    tv.tv_sec = timeout_ms / 1000;
    tv.tv_usec = (timeout_ms % 1000) * 1000;
    int r = select(maxfd + 1, &rfds, &wfds, NULL, &tv);
    if (!g_is_running) return;
    if (r < 0) {
        if (errno == EINTR) return;
        LOGE("pump select: %s", strerror(errno));
        return;
    }
    if (r == 0) {
        // только таймауты
    }

    if (FD_ISSET(g_tun_fd, &rfds)) {
        unsigned char buf[BUFFER_SIZE];
        ssize_t n = read(g_tun_fd, buf, BUFFER_SIZE);
        if (n > 0) {
            STAT_ADD(tun_rx_pkts, 1);
            STAT_ADD(tun_rx_bytes, n);
            if ((buf[0] >> 4) == 4 && n >= 20) {
                int proto = buf[9];
                int ihl = (buf[0] & 0x0F) * 4;
                if (ihl >= 20 && proto == 17 && n >= ihl + 8) { // UDP
                    int dst_port = (buf[ihl + 2] << 8) | buf[ihl + 3];
                    if (dst_port == 443) {
                        // Drop QUIC → приложение уйдёт на TCP
                        STAT_ADD(quic_dropped, 1);
                    } else if (dst_port == 53) {
                        handle_dns_packet(buf, n, ihl);
                    }
                    // прочий UDP (STUN и т.п.) читаем и отбрасываем
                } else if (ihl >= 20 && proto == 6 && n >= ihl + 20) { // TCP → engine
                    duo_dispatch_tcp(buf, n);
                }
            }
        } else if (n == 0) {
            return; // tun закрыт
        } else {
            if (errno != EAGAIN && errno != EINTR) {
                LOGW("tun read: %s", strerror(errno));
            }
        }
    }

    // События сокетов (сверяем snapshot с текущим состоянием — fd мог переиспользоваться)
    for (int i = 0; i < MAX_TCP_SESSIONS; i++) {
        if (snap_fd[i] < 0) continue;
        TcpSession *s = &g_sessions[i];
        if (!s->active || s->sock != snap_fd[i]) continue;
        if (snap_connecting[i]) {
            if (FD_ISSET(snap_fd[i], &wfds)) session_on_writable(s);
            continue;
        }
        if (s->connecting) continue;
        if (FD_ISSET(snap_fd[i], &rfds)) {
            if (g_sessions[i].active && g_sessions[i].sock == snap_fd[i]) {
                handle_sess_socket_read(s);
            }
        }
    }

    // Таймауты: connect (multi-port) и idle-ротация
    int64_t now = now_ms();
    for (int i = 0; i < MAX_TCP_SESSIONS; i++) {
        TcpSession *s = &g_sessions[i];
        if (!s->active) continue;
        if (s->connecting && now >= s->connect_deadline_ms) {
            s->last_errno = ETIMEDOUT;
            LOGW("connect timeout → next port (idx %d)", s->port_idx + 1);
            session_fail_next_port(s);
            continue;
        }
        if (now - s->last_ms > TCP_IDLE_TIMEOUT_MS) {
            if (s->active) {
                sess_send_rst(s);
                sess_free(s, JR_IDLE);
            }
        }
    }
}

/** Вход TCP-сегмента из tun0 в статус-машину сессий. */
static void duo_dispatch_tcp(unsigned char *pkt, ssize_t n) {
    int ihl = (pkt[0] & 0x0F) * 4;
    if (ihl < 20 || n < ihl + 20) return;
    int ip_total = (pkt[2] << 8) | pkt[3];
    if (ip_total > n) ip_total = (int)n;
    uint16_t frag = (uint16_t)((pkt[6] << 8) | pkt[7]);
    if ((frag & 0x3FFF) != 0) return; // фрагменты не поддерживаем

    uint32_t src_ip, dst_ip;
    memcpy(&src_ip, pkt + 12, 4);
    memcpy(&dst_ip, pkt + 16, 4);
    const unsigned char *t = pkt + ihl;
    uint16_t sport = (uint16_t)((t[0] << 8) | t[1]);
    uint16_t dport = (uint16_t)((t[2] << 8) | t[3]);
    uint32_t seq, ack;
    memcpy(&seq, t + 4, 4);
    seq = ntohl(seq);
    memcpy(&ack, t + 8, 4);
    ack = ntohl(ack);
    int doff = (t[12] >> 4) * 4;
    if (doff < 20 || ihl + doff > ip_total) return;
    uint8_t flags = t[13];
    uint32_t wnd = (uint32_t)((t[14] << 8) | t[15]);
    int payload_len = ip_total - ihl - doff;
    const unsigned char *payload = t + doff;

    TcpSession *s = sess_find(src_ip, sport, dst_ip, dport);

    if ((flags & 0x02) && !(flags & 0x10)) { // чистый SYN
        if (s != NULL) {
            if (s->state == TS_SYN_RCVD) sess_send_synack(s); // ретрансмит SYN-ACK
            return;
        }
        s = sess_alloc();
        if (s == NULL) {
            LOGW("TCP session table full — drop SYN");
            return;
        }
        s->cli_ip = src_ip;
        s->cli_port = sport;
        s->dst_ip = dst_ip;
        s->dst_port = dport;
        s->state = TS_SYN_RCVD;
        s->their_seq = seq + 1;
        s->their_window = wnd;
        s->our_seq = g_next_isn;
        g_next_isn += 64000;
        s->last_ms = now_ms();
        STAT_ADD(tcp_created, 1);
        STAT_ADD(tcp_active, 1);
        {
            int64_t act = STAT_GET(tcp_active);
            if (act > STAT_GET(tcp_active_peak)) STAT_SET(tcp_active_peak, act);
        }
        sess_send_synack(s); // our_seq++ (SYN занимает номер)
        s->their_ack = s->our_seq; // клиент ещё не подтвердил — in-flight = 0
        session_begin_connect(s);
        return;
    }

    if (s == NULL) return; // сегмент без SYN-хэндшейка — дропаем

    if (flags & 0x04) { // RST от клиента
        sess_free(s, JR_RST);
        return;
    }
    s->last_ms = now_ms();
    if (flags & 0x10) {
        s->their_ack = ack;
        s->their_window = wnd;
        if (s->state == TS_SYN_RCVD) s->state = TS_ESTABLISHED;
    }

    // --- данные от приложения ---
    if (payload_len > 0) {
        if (seq == s->their_seq) {
            s->their_seq += (uint32_t)payload_len;
            s->bytes_up += payload_len;
            if (s->sock >= 0 && !s->connecting) {
                if (!s->desync_done) {
                    apply_desync(s->sock, payload, (size_t)payload_len);
                    s->desync_done = 1;
                } else {
                    send_all(s->sock, payload, (size_t)payload_len);
                }
            } else if (s->fin_sent) {
                // соединение уже закрыто в нашу сторону — данные отбрасываем
            } else {
                if (s->pend_len + (size_t)payload_len > TCP_PEND_MAX) {
                    sess_send_rst(s);
                    sess_free(s, JR_RST);
                    return;
                }
                memcpy(s->pend + s->pend_len, payload, (size_t)payload_len);
                s->pend_len += (size_t)payload_len;
            }
            sess_send_ack(s);
        } else {
            // дубликат или пропуск — форсируем ретрансмит текущим ack
            sess_send_ack(s);
        }
    }

    // --- FIN от клиента (его seq = seq + поглощённые данные) ---
    if (flags & 0x01 && s->active) {
        if (seq + (uint32_t)payload_len == s->their_seq) {
            s->their_seq++; // FIN занимает один seq
            s->fin_from_client = 1;
            if (s->sock >= 0 && !s->connecting && !s->fin_sent) {
                shutdown(s->sock, SHUT_WR);
            }
            sess_send_ack(s);
            if (s->fin_sent) sess_free(s, JR_FIN);
        } else {
            sess_send_ack(s); // неожиданный FIN — ретрансмит
        }
    }
}

static void cleanup_tcp_sessions(void) {
    for (int i = 0; i < MAX_TCP_SESSIONS; i++) {
        if (g_sessions[i].active) sess_free(&g_sessions[i], JR_STOP);
    }
}

// ------------------------------------------------------------ TUN reader (event loop)

static void *tun_reader_thread(void *arg) {
    (void)arg;
    LOGI("Native TUN loop started on fd %d (QUIC drop + DNS relay + TCP NAT)", g_tun_fd);

    while (g_is_running && g_tun_fd >= 0) {
        pump_tcp_once(1000);
    }

    cleanup_tcp_sessions();
    LOGI("Native TUN loop stopped");
    return NULL;
}

// ------------------------------------------------------------ JNI

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void)reserved;
    g_jvm = vm;
    return JNI_VERSION_1_6;
}

JNIEXPORT jint JNICALL
Java_app_duo_home_data_vpn_DuoVpnNative_startTunnel(JNIEnv *env, jobject thiz, jobject vpn_service, jint tun_fd, jint strategy) {
    (void)thiz;
    if (g_is_running) return 0;
    g_is_running = 1;
    g_strategy = strategy;

    // Чистые счётчики и журнал на каждую сессию движка
    memset(&g_stats, 0, sizeof(g_stats));
    pthread_mutex_lock(&g_journal_lock);
    g_journal_pos = 0;
    g_journal_count = 0;
    memset(g_journal, 0, sizeof(g_journal));
    pthread_mutex_unlock(&g_journal_lock);

    if (g_vpn_service_obj) {
        (*env)->DeleteGlobalRef(env, g_vpn_service_obj);
    }
    g_vpn_service_obj = (*env)->NewGlobalRef(env, vpn_service);

    jclass cls = (*env)->GetObjectClass(env, vpn_service);
    g_protect_method = (*env)->GetMethodID(env, cls, "protect", "(I)Z");

    if (tun_fd >= 0) {
        g_tun_fd = tun_fd;
        pthread_create(&g_tun_thread, NULL, tun_reader_thread, NULL);
    } else {
        g_tun_fd = -1; // TURBO: только прокси, туннель не поднимаем
        LOGI("TURBO mode: proxy-only, no TUN reader");
    }
    pthread_create(&g_server_thread, NULL, proxy_server_thread, NULL);

    LOGI("Native Tunnel Started (Strategy: %d)", strategy);
    return 1;
}

JNIEXPORT jint JNICALL
Java_app_duo_home_data_vpn_DuoVpnNative_stopTunnel(JNIEnv *env, jobject thiz) {
    (void)env;
    (void)thiz;
    if (!g_is_running) return 0;
    g_is_running = 0;

    if (g_server_sock >= 0) {
        close(g_server_sock); // разблокирует accept()
        g_server_sock = -1;
    }
    if (g_tun_fd >= 0) {
        close(g_tun_fd); // разблокирует select/read в tun-потоке
        g_tun_fd = -1;
    }
    // GlobalRef намеренно НЕ удаляем: отсоединённые потоки прокси ещё могут звать
    // protect() секунды после остановки (UAF). Освобождается при следующем startTunnel.

    LOGI("Native Tunnel Stopped");
    return 1;
}

JNIEXPORT jboolean JNICALL
Java_app_duo_home_data_vpn_DuoVpnNative_isTunnelRunning(JNIEnv *env, jobject thiz) {
    (void)env;
    (void)thiz;
    return g_is_running ? JNI_TRUE : JNI_FALSE;
}

/** Живая статистика одной строкой `k=v` (парсится в Kotlin: NativeStats.parse). */
JNIEXPORT jstring JNICALL
Java_app_duo_home_data_vpn_DuoVpnNative_nativeStats(JNIEnv *env, jobject thiz) {
    (void)thiz;
    char buf[1024];
    snprintf(buf, sizeof(buf),
        "tun_rx_pkts=%lld tun_rx_bytes=%lld tun_tx_pkts=%lld tun_tx_bytes=%lld "
        "tcp_created=%lld tcp_active=%lld tcp_peak=%lld tcp_fin=%lld tcp_rst=%lld "
        "tcp_cfail=%lld tcp_idle=%lld dns_seen=%lld dns_ok=%lld dns_err=%lld "
        "quic=%lld socks=%lld socks_ok=%lld socks_fail=%lld tg_sess=%lld desync=%lld "
        "tg80=%lld/%lld tg5222=%lld/%lld tg8888=%lld/%lld tg443=%lld/%lld "
        "tg_errno=%lld socks_up=%lld socks_down=%lld",
        (long long)STAT_GET(tun_rx_pkts), (long long)STAT_GET(tun_rx_bytes),
        (long long)STAT_GET(tun_tx_pkts), (long long)STAT_GET(tun_tx_bytes),
        (long long)STAT_GET(tcp_created), (long long)STAT_GET(tcp_active),
        (long long)STAT_GET(tcp_active_peak), (long long)STAT_GET(tcp_fin),
        (long long)STAT_GET(tcp_rst), (long long)STAT_GET(tcp_cfail),
        (long long)STAT_GET(tcp_idle), (long long)STAT_GET(dns_seen),
        (long long)STAT_GET(dns_relayed), (long long)STAT_GET(dns_errors),
        (long long)STAT_GET(quic_dropped), (long long)STAT_GET(socks_clients),
        (long long)STAT_GET(socks_ok), (long long)STAT_GET(socks_fail),
        (long long)STAT_GET(tg_sessions), (long long)STAT_GET(desync_applied),
        (long long)STAT_GET(tg_tried[0]), (long long)STAT_GET(tg_ok[0]),
        (long long)STAT_GET(tg_tried[1]), (long long)STAT_GET(tg_ok[1]),
        (long long)STAT_GET(tg_tried[2]), (long long)STAT_GET(tg_ok[2]),
        (long long)STAT_GET(tg_tried[3]), (long long)STAT_GET(tg_ok[3]),
        (long long)STAT_GET(tg_last_errno),
        (long long)STAT_GET(socks_up_bytes), (long long)STAT_GET(socks_down_bytes));
    return (*env)->NewStringUTF(env, buf);
}

/** Кольцевой журнал: строки `uptime|origin|ip|port|host|errno|ports|reason|up|down`. */
JNIEXPORT jstring JNICALL
Java_app_duo_home_data_vpn_DuoVpnNative_nativeJournal(JNIEnv *env, jobject thiz) {
    (void)thiz;
    char buf[24576];
    buf[0] = '\0'; // пустой журнал → пустая строка, а не мусор из стека
    size_t off = 0;
    pthread_mutex_lock(&g_journal_lock);
    int n = g_journal_count;
    int start = (g_journal_count < DUO_JOURNAL_MAX) ? 0 : g_journal_pos;
    for (int i = 0; i < n && off + 256 < sizeof(buf); i++) {
        const DuoJournalEntry *e = &g_journal[(start + i) % DUO_JOURNAL_MAX];
        char ip[20] = "";
        if (e->dst_ip != 0) {
            unsigned char b[4];
            memcpy(b, &e->dst_ip, 4);
            snprintf(ip, sizeof(ip), "%u.%u.%u.%u", b[0], b[1], b[2], b[3]);
        }
        int w = snprintf(buf + off, sizeof(buf) - off,
                         "%lld|%u|%s|%u|%s|%d|%u|%u|%lld|%lld\n",
                         (long long)e->ts_ms, (unsigned)e->origin, ip,
                         (unsigned)e->dst_port, e->host, e->connect_errno,
                         (unsigned)e->ports_mask, (unsigned)e->reason,
                         (long long)e->bytes_up, (long long)e->bytes_down);
        if (w < 0 || (size_t)w >= sizeof(buf) - off) break;
        off += (size_t)w;
    }
    pthread_mutex_unlock(&g_journal_lock);
    return (*env)->NewStringUTF(env, buf);
}
