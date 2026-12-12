// Duo Native VPN Core (libduovpn.so) — v0.8.6
//   1) SOCKS5 + HTTP CONNECT прокси на 127.0.0.1:10808 с DPI-desync;
//      отказы по RFC 1928 (05 FF/07/08) вместо молчаливого close (шторм ретраев);
//   2) Telegram Multi-Port Failover: неблокирующий connect 80 → 5222 → 8888 → 443
//      (операторы режут SYN к DC 149.154./91.108. на 443 до 75 с — таймаут 1.2 с/порт)
//      + per-dest backoff: 2 провала → fail-fast 5…30 с (конец шторма ретраев);
//   3) TUN: дроп QUIC (UDP 443), DNS Relay через защищённый сокет на 8.8.8.8:53
//      (IP/UDP чексуммы считаются и хранятся в native-домене — иначе ядро отбрасывает ответ);
//   4) TUN: TCP NAT Session Engine — свой SYN→SYN-ACK, нарезка ответов ≤ MSS (1240 при
//      tun MTU 1280), первый полёт через apply_desync, окно клиента, FIN/RST, idle-ротация;
//   5) MASQUE mtcp (второй транспорт): маршрутизация чёрных дыр Telegram DC, Meta
//      (Instagram/Facebook) и YouTube/Google через H2-туннель WARP (Kotlin) — свой TCP
//      поверх капсул, RTO/окно/фин, JNI-мост masquePacket/configureMasque + masqueOutbound.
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

// MASQUE mtcp (v0.8.5) — определения в конце файла
static int masque_route(uint32_t dst_n);
static void masque_emit(const unsigned char *pkt, size_t len);
static void mtcp_client_input(const unsigned char *pkt, size_t len);
static int mtcp_open_socks(uint32_t dst_n, uint16_t dst_port_host);
static void mtcp_attach_client_fd(int idx, int fd);
static void mtcp_snapshot(int *act, int *syn, int *est);
static int mtcp_socks_loop(int fd, int sess);
static void mtcp_session_close(int idx, uint8_t jr_reason);
static void masque_reset_all(void);
static void mtcp_tick(void);
static volatile int g_masque_enabled;       // определения — в модуле mtcp (конец файла)
static uint32_t g_masque_src_ip;
static jclass g_masque_cls;
static jmethodID g_masque_outbound_method;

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
    int64_t mtcp_full;                   // «таблица полна»: masque-маршрут без слота
    int64_t mtcp_unmatched;              // входящие от сервера без найденной сессии
} DuoStats;
static DuoStats g_stats;

#define STAT_ADD(field, n) __atomic_add_fetch(&g_stats.field, (int64_t)(n), __ATOMIC_RELAXED)
#define STAT_SET(field, v) __atomic_store_n(&g_stats.field, (int64_t)(v), __ATOMIC_RELAXED)
#define STAT_GET(field) __atomic_load_n(&g_stats.field, __ATOMIC_RELAXED)

// Причины закрытия соединения в журнале
enum { JR_FIN = 0, JR_RST, JR_CONNECT_FAIL, JR_IDLE, JR_STOP, JR_SOCKS_OK, JR_SOCKS_FAIL };

#define DUO_JOURNAL_MAX 200
// Стол masque-сессий (наверху: nativeStats() делает срез под локом до определений mtcp-модуля)
#define MTCP_MAX 64
enum { MT_SYN_SENT = 0, MT_ESTABLISHED };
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
    // Rate-limit отказов (v0.8.6): та же цель+причина (< 3 с) не дублируется —
    // иначе шторм ретраев забивает кольцо и живые соединения вытесняются.
    if (reason == JR_CONNECT_FAIL || reason == JR_SOCKS_FAIL) {
        int64_t now = now_ms();
        for (int k = 1; k <= 16 && k <= g_journal_count; k++) {
            const DuoJournalEntry *p =
                &g_journal[(g_journal_pos + DUO_JOURNAL_MAX - k) % DUO_JOURNAL_MAX];
            if (p->reason == reason && p->origin == origin && p->dst_port == dst_port &&
                p->dst_ip == dst_ip &&
                strcmp(p->host, host != NULL ? host : "") == 0 &&
                now - p->ts_ms < 3000) {
                pthread_mutex_unlock(&g_journal_lock);
                return;
            }
        }
    }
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

// ------------------------------------------- per-dest connect backoff (v0.8.6)
// Провал connect к цели → fail-fast: SYN той же цели в течение окна отклоняется
// мгновенно (RST/SOCKS-отказ), иначе Telegram ретраит каждую секунду и каждая
// попытка жрёт 4×1.2 с multi-port failover — шторм записей в журнале (v0.8.4.2).

#define BACKOFF_MAX 64
typedef struct { uint32_t ip; uint8_t fails; int64_t until_ms; } DestBackoff;
static DestBackoff g_backoff[BACKOFF_MAX];
static pthread_mutex_t g_backoff_lock = PTHREAD_MUTEX_INITIALIZER;

static int64_t backoff_window_ms(int fails) {
    int shift = fails - 2; // 2-й провал → 5 с, дальше ×2
    if (shift < 0) return 0;
    int64_t w = 5000LL << (shift > 3 ? 3 : shift);
    return w > 30000 ? 30000 : w;
}

/** 1 — цель в окне fail-fast (повторную пробу делать не надо). */
static int backoff_should_fail(uint32_t dst_n) {
    if (dst_n == 0) return 0;
    int64_t now = now_ms();
    int r = 0;
    pthread_mutex_lock(&g_backoff_lock);
    for (int i = 0; i < BACKOFF_MAX; i++) {
        if (g_backoff[i].ip == dst_n) {
            r = (g_backoff[i].until_ms > now) ? 1 : 0;
            break;
        }
    }
    pthread_mutex_unlock(&g_backoff_lock);
    return r;
}

static void backoff_note_fail(uint32_t dst_n) {
    if (dst_n == 0) return;
    int64_t now = now_ms();
    pthread_mutex_lock(&g_backoff_lock);
    int slot = -1, empty = -1;
    for (int i = 0; i < BACKOFF_MAX; i++) {
        if (g_backoff[i].ip == dst_n) { slot = i; break; }
        if (g_backoff[i].ip == 0 && empty < 0) empty = i;
    }
    if (slot < 0) slot = (empty >= 0) ? empty : (int)(now % BACKOFF_MAX);
    DestBackoff *b = &g_backoff[slot];
    if (b->ip != dst_n) { b->ip = dst_n; b->fails = 0; }
    if (b->fails < 8) b->fails++;
    b->until_ms = now + backoff_window_ms(b->fails);
    pthread_mutex_unlock(&g_backoff_lock);
}

static void backoff_note_ok(uint32_t dst_n) {
    if (dst_n == 0) return;
    pthread_mutex_lock(&g_backoff_lock);
    for (int i = 0; i < BACKOFF_MAX; i++) {
        if (g_backoff[i].ip == dst_n) {
            g_backoff[i].ip = 0;
            g_backoff[i].fails = 0;
            g_backoff[i].until_ms = 0;
            break;
        }
    }
    pthread_mutex_unlock(&g_backoff_lock);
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
            if (res == 0) {
                errno = ETIMEDOUT; // таймаут select — иначе в журнале остаётся враньё EINPROGRESS
            } else if (res > 0) {
                int err = 0;
                socklen_t elen = sizeof(err);
                getsockopt(sock, SOL_SOCKET, SO_ERROR, &err, &elen);
                if (err == 0) {
                    fcntl(sock, F_SETFL, flags);
                    return 0; // Success
                }
                errno = err; // конкретная причина (ECONNREFUSED и пр.)
            }
            // res < 0 — errno уже от select
        }
        fcntl(sock, F_SETFL, flags);
        return -1;
    }
    fcntl(sock, F_SETFL, flags);
    return 0;
}

/** Уже резолвленый IP (network order) → защищённый TCP-сокет с таймаутом; -1 — не удалось. */
static int connect_resolved(uint32_t dst_n, int port, int timeout_ms) {
    if (dst_n == 0) {
        errno = EHOSTUNREACH;
        return -1;
    }
    int fd = socket(AF_INET, SOCK_STREAM, 0);
    if (fd < 0) return -1;
    protect_socket(fd);
    int flag = 1;
    setsockopt(fd, IPPROTO_TCP, TCP_NODELAY, (char *)&flag, sizeof(int));
    struct sockaddr_in a;
    memset(&a, 0, sizeof(a));
    a.sin_family = AF_INET;
    a.sin_port = htons((uint16_t)port);
    a.sin_addr.s_addr = dst_n;
    if (connect_with_timeout(fd, (struct sockaddr *)&a, sizeof(a), timeout_ms) == 0) return fd;
    close(fd);
    return -1;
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
        errno = EHOSTUNREACH; // getaddrinfo не трогает errno — в журнале иначе 0
        LOGE("resolve failed: %s:%d", host, port);
        return -1;
    }
    uint32_t dst_n = ((const struct sockaddr_in *)res->ai_addr)->sin_addr.s_addr;
    freeaddrinfo(res);
    return connect_resolved(dst_n, port, timeout_ms);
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
 * [dst_n] — заранее резолвленый IP (network order), 0 если DNS упал.
 */
static int open_remote_socks(const char *dest_ip, int dest_port, uint32_t dst_n) {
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
        errno = ETIMEDOUT; // иначе в журнале остаётся errno от close()
        return -1;
    }
    if (dst_n != 0) return connect_resolved(dst_n, dest_port, STD_CONNECT_TIMEOUT_MS);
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
        // 1. SOCKS5 Negotiation (RFC 1928). Отказы отвечаем явно: молчаливый
        // close оставляет клиента висеть и ретраить — это и был шторм (v0.8.4.2).
        if (n < 2) {
            close(client_fd);
            return NULL;
        }
        int has_noauth = 0;
        for (int i = 0; i < buf[1] && 2 + i < n; i++) {
            if (buf[2 + i] == 0x00) has_noauth = 1;
        }
        if (!has_noauth) {
            send_all(client_fd, "\x05\xFF", 2); // no acceptable methods
            close(client_fd);
            return NULL;
        }
        if (send_all(client_fd, "\x05\x00", 2) < 0) { // No Auth
            close(client_fd);
            return NULL;
        }

        n = recv(client_fd, buf, BUFFER_SIZE, 0);
        if (n < 4) {
            close(client_fd);
            return NULL;
        }
        if (buf[1] != 0x01) { // CONNECT only — явный отказ по RFC 1928 §3
            journal_record(1, 0, 0, "", JR_SOCKS_FAIL, EOPNOTSUPP, 0, 0, 0);
            send_all(client_fd, "\x05\x07\x00\x01\x00\x00\x00\x00\x00\x00", 10); // command not supported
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
            // ATYP не поддерживается (IPv6 и пр.) — отказ по RFC, не молчаливый close
            send_all(client_fd, "\x05\x08\x00\x01\x00\x00\x00\x00\x00\x00", 10); // atyp not supported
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

    // Резолв один раз (v0.8.6): общий для masque-ветки, fail-fast backoff и
    // прямого connect — повторный getaddrinfo внутри connect_standard убран.
    uint32_t dst_n = 0;
    int have_ip = (inet_pton(AF_INET, dest_ip, &dst_n) == 1);
    if (!have_ip) {
        struct addrinfo hints, *res = NULL;
        memset(&hints, 0, sizeof(hints));
        hints.ai_family = AF_INET;
        hints.ai_socktype = SOCK_STREAM;
        if (getaddrinfo(dest_ip, NULL, &hints, &res) == 0 && res != NULL) {
            memcpy(&dst_n, &((struct sockaddr_in *)res->ai_addr)->sin_addr, 4);
            have_ip = 1;
        }
        if (res != NULL) freeaddrinfo(res);
    }

    // MASQUE: цель в чёрной дыре (или домен, резолвящийся в неё) → mtcp-сессия,
    // пока H2-туннель поднят. Ветка ДО backoff: туннель работает, даже если цель
    // недавно падала напрямую.
    if (g_masque_enabled && have_ip && masque_route(dst_n)) {
        int sess = mtcp_open_socks(dst_n, (uint16_t)dest_port);
        if (sess >= 0) {
            mtcp_attach_client_fd(sess, client_fd);
            // write() из потока туннеля (под локом mtcp) не должен зависнуть
            // на клиенте, который перестал читать: 300 мс → дроп + ретрансмит
            struct timeval sndto = { .tv_sec = 0, .tv_usec = 300000 };
            setsockopt(client_fd, SOL_SOCKET, SO_SNDTIMEO, &sndto, sizeof(sndto));
            STAT_ADD(socks_ok, 1);
            if (is_http) {
                send_all(client_fd, "HTTP/1.1 200 Connection Established\r\n\r\n", 39);
            } else {
                send_all(client_fd, "\x05\x00\x00\x01\x00\x00\x00\x00\x10\x00", 10);
            }
            mtcp_socks_loop(client_fd, sess);
            mtcp_session_close(sess, JR_FIN);
            close(client_fd);
            return NULL;
        }
        // Masque-маршрут, но слот не получен: direct в чёрную дыру всё равно
        // упрётся в ETIMEDOUT (минуты ожидания у клиента). Отказываем сразу
        // с различающим errno в журнале: EPERM — туннель выключен,
        // EHOSTUNREACH — нет src-IP, ENOSPC — стол mtcp полон.
        int why = !g_masque_enabled ? EPERM
                : (g_masque_src_ip == 0 ? EHOSTUNREACH : ENOSPC);
        STAT_ADD(socks_fail, 1);
        journal_record(1, dst_n, (uint16_t)dest_port, dest_ip, JR_SOCKS_FAIL, why, 0, 0, 0);
        if (is_http) {
            send_all(client_fd, "HTTP/1.1 503 Service Unavailable\r\n\r\n", 36);
        } else {
            send_all(client_fd, "\x05\x05\x00\x01\x00\x00\x00\x00\x00\x00", 10);
        }
        close(client_fd);
        return NULL;
    }

    // Fail-fast (v0.8.6): цель недавно падала — не пробуем снова (окно до 30 с),
    // иначе шторм ретраев жрёт 4×1.2 с failover на каждую попытку.
    if (have_ip && backoff_should_fail(dst_n)) {
        STAT_ADD(socks_fail, 1);
        journal_record(1, dst_n, (uint16_t)dest_port, dest_ip, JR_SOCKS_FAIL, ETIMEDOUT, 0, 0, 0);
        if (is_http) {
            send_all(client_fd, "HTTP/1.1 502 Bad Gateway\r\n\r\n", 28);
        } else {
            send_all(client_fd, "\x05\x05\x00\x01\x00\x00\x00\x00\x00\x00", 10);
        }
        close(client_fd);
        return NULL;
    }

    int remote_fd;
    if (have_ip) {
        remote_fd = is_http ? connect_resolved(dst_n, dest_port, STD_CONNECT_TIMEOUT_MS)
                            : open_remote_socks(dest_ip, dest_port, dst_n);
    } else {
        // DNS упал — connect_standard повторит запрос и упадёт с EHOSTUNREACH
        remote_fd = connect_standard(dest_ip, dest_port, STD_CONNECT_TIMEOUT_MS);
    }
    if (remote_fd < 0) {
        int conn_err = errno;
        if (have_ip) backoff_note_fail(dst_n);
        STAT_ADD(socks_fail, 1);
        journal_record(1, dst_n, (uint16_t)dest_port, dest_ip, JR_SOCKS_FAIL, conn_err, 0, 0, 0);
        if (is_http) {
            send_all(client_fd, "HTTP/1.1 502 Bad Gateway\r\n\r\n", 28);
        } else {
            send_all(client_fd, "\x05\x05\x00\x01\x00\x00\x00\x00\x00\x00", 10); // Refused
        }
        close(client_fd);
        return NULL;
    }
    if (have_ip) backoff_note_ok(dst_n);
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

/** Собрать IPv4/TCP-пакет в [out] (чексуммы — native-хранение); 0 — не влезло. */
static size_t build_ip_tcp(unsigned char *out, size_t out_cap,
                           uint32_t src, uint32_t dst, uint16_t sport, uint16_t dport,
                           uint32_t seq, uint32_t ack, uint8_t flags,
                           const void *payload, size_t plen) {
    if (plen > TCP_SLICE_MSS || out_cap < 40 + plen) return 0;
    size_t total = 40 + plen;
    memset(out, 0, 40);

    out[0] = 0x45;
    out[2] = (uint8_t)((total >> 8) & 0xFF);
    out[3] = (uint8_t)(total & 0xFF);
    out[4] = (uint8_t)((g_ip_id >> 8) & 0xFF);
    out[5] = (uint8_t)(g_ip_id & 0xFF);
    g_ip_id++;
    out[6] = 0x40; // DF — пакеты ≤ MTU, фрагментация не нужна
    out[8] = 64;   // TTL
    out[9] = 6;    // TCP
    memcpy(out + 12, &src, 4);
    memcpy(out + 16, &dst, 4);

    unsigned char *t = out + 20;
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

    uint16_t ipcs = compute_checksum(out, 20);
    memcpy(out + 10, &ipcs, 2);
    uint16_t tcpcs = tcp_checksum(src, dst, t, 20 + plen);
    memcpy(t + 16, &tcpcs, 2);
    return total;
}

/** IPv4-пакет TCP в tun0 с корректными IP/TCP-чексуммами (native-хранение). */
static void tun_write_ip_tcp(uint32_t src, uint32_t dst, uint16_t sport, uint16_t dport,
                             uint32_t seq, uint32_t ack, uint8_t flags,
                             const void *payload, size_t plen) {
    if (g_tun_fd < 0) return;
    unsigned char pkt[40 + TCP_SLICE_MSS];
    size_t total = build_ip_tcp(pkt, sizeof(pkt), src, dst, sport, dport,
                                seq, ack, flags, payload, plen);
    if (total == 0) return;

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
    // Fail-fast (v0.8.6): цель недавно падала — мгновенный RST без пробы,
    // иначе ретраи приложения жрут 4×1.2 с failover на каждую попытку.
    if (backoff_should_fail(s->dst_ip)) {
        s->last_errno = ETIMEDOUT;
        sess_send_rst(s);
        sess_free(s, JR_CONNECT_FAIL);
        return;
    }
    const int *tg_ports = NULL;
    int n_tg = tg_port_list(s->dst_ip, s->dst_port, &tg_ports);
    int port;
    int timeout_ms;
    if (n_tg > 0) {
        if (s->port_idx >= n_tg) {
            backoff_note_fail(s->dst_ip);
            sess_send_rst(s);
            sess_free(s, JR_CONNECT_FAIL);
            return;
        }
        port = tg_ports[s->port_idx];
        timeout_ms = TG_CONNECT_TIMEOUT_MS;
    } else {
        if (s->port_idx > 0) {
            backoff_note_fail(s->dst_ip);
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
        backoff_note_ok(s->dst_ip);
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
        backoff_note_ok(s->dst_ip);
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

    // MASQUE (v0.8.5): маршрутизируемые цели (чёрные дыры Telegram DC) — свой TCP
    // поверх капсул WARP-туннеля; TcpSession не создаётся.
    if (masque_route(dst_ip)) {
        mtcp_client_input(pkt, (size_t)ip_total);
        return;
    }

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
        mtcp_tick(); // RTO/таймауты masque-сессий (гранулярность ≤1 с)
    }

    cleanup_tcp_sessions();
    masque_reset_all();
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

    // C → Kotlin: статический MasqueTunnel.masqueOutbound([B)V (мост в H2-туннель)
    if (g_masque_cls) {
        (*env)->DeleteGlobalRef(env, g_masque_cls);
        g_masque_cls = NULL;
        g_masque_outbound_method = NULL;
    }
    {
        jclass mcls = (*env)->FindClass(env, "app/duo/home/vpn/masque/MasqueTunnel");
        if (mcls != NULL) {
            g_masque_cls = (jclass)(*env)->NewGlobalRef(env, mcls);
            g_masque_outbound_method = (*env)->GetStaticMethodID(
                env, mcls, "masqueOutbound", "([B)V");
            (*env)->DeleteLocalRef(env, mcls);
            if (!g_masque_outbound_method) (*env)->ExceptionClear(env);
        } else {
            (*env)->ExceptionClear(env); // класс нет — туннель MASQUE просто не поднимется
        }
    }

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
    masque_reset_all(); // RST всех masque-сессий приложение видят закрытие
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
    // Срез mtcp-стола под локом: живёт ли masque-маршрутизация и не забит ли стол
    int m_act = 0, m_syn = 0, m_est = 0;
    mtcp_snapshot(&m_act, &m_syn, &m_est);
    char buf[1024];
    snprintf(buf, sizeof(buf),
        "tun_rx_pkts=%lld tun_rx_bytes=%lld tun_tx_pkts=%lld tun_tx_bytes=%lld "
        "tcp_created=%lld tcp_active=%lld tcp_peak=%lld tcp_fin=%lld tcp_rst=%lld "
        "tcp_cfail=%lld tcp_idle=%lld dns_seen=%lld dns_ok=%lld dns_err=%lld "
        "quic=%lld socks=%lld socks_ok=%lld socks_fail=%lld tg_sess=%lld desync=%lld "
        "tg80=%lld/%lld tg5222=%lld/%lld tg8888=%lld/%lld tg443=%lld/%lld "
        "tg_errno=%lld socks_up=%lld socks_down=%lld "
        "masque=%d masque_src=%d mtcp_act=%d mtcp_syn=%d mtcp_est=%d mtcp_full=%lld "
        "mtcp_unmatched=%lld",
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
        (long long)STAT_GET(socks_up_bytes), (long long)STAT_GET(socks_down_bytes),
        g_masque_enabled, g_masque_src_ip,
        m_act, m_syn, m_est, (long long)STAT_GET(mtcp_full),
        (long long)STAT_GET(mtcp_unmatched));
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

// ============================================================ MASQUE mtcp engine (v0.8.5)
// Второй транспорт Duo: TCP-сессии для маршрутов masque_route() (чёрные дыры Telegram DC)
// поверх капсул WARP MASQUE. Два НЕЗАВИСИМЫХ seq-пространства на сессию:
//   южное — мы «сервер» для приложения: SYN-ACK/данные в tun0 либо запись в SOCKS
//           client_fd; полезная нагрузка южного направления не буферизуется
//           (tun-запись атомарна, client_fd — локальный сокет): потеря → ретрансмит
//           приложения по нашему ACK;
//   северное — мы «клиент» Cloudflare: una[] ≤32 КБ, RTO 500 мс → 3 с, ≤8 ретраев,
//           окно сервера учитывается; отдача — masquePacket → Kotlin H2-туннель.
// Порт/адрес северного источника: g_masque_src_ip:nport (туннельный v4 WARP).
// MTCP_MAX и enum MT_SYN_SENT объявлены наверху файла (нужны nativeStats).

#define MTCP_MSS 1200             // полёт: 40 + 1200 = 1240 ≤ MTU 1280
#define MTCP_RTO_MS 500
#define MTCP_RTO_MAX_MS 3000
#define MTCP_RETRIES 8
#define MTCP_IDLE_MS 120000       // простой 2 мин → закрытие
#define MTCP_SND_BUF 32768        // максимум не подтверждённого северного полезного груза

typedef struct {
    int active;
    int via_tun;                  // 1: южные пакеты в tun0; 0: запись в client_fd (SOCKS)
    int client_fd;                // только SOCKS (закрывает владелец-поток)
    uint32_t gen;                 // поколение слота (защита от reuse при cond-wait)

    // 4-тапл; порты — HOST order (как в TcpSession)
    uint32_t app_ip;              // network order: клиент tun / синтетика SOCKS
    uint16_t app_port;
    uint16_t nport;               // наш исходящий порт в капсулах
    uint32_t dst_ip;              // network order: реальный сервер
    uint16_t dst_port;

    uint8_t state;
    int srv_syn_ok, app_syn_ok;
    int app_fin, srv_fin, fin_sent;

    // южное направление (наш seq как «сервера» приложению)
    uint32_t app_isn;
    uint32_t our_srv_isn;
    uint32_t s2c_nxt;             // следующий seq к приложению
    uint32_t s2c_rcv;             // ожидаемый seq от приложения

    // северное направление (наш seq как «клиента» CF)
    uint32_t our_cli_isn;
    uint32_t data_seq;            // seq una[0]
    size_t una_len, tx_pos;       // байт в una[] / отправлено из них
    unsigned char una[MTCP_SND_BUF];
    uint32_t c2s_rcv;             // rcv_nxt сервера
    uint32_t srv_ack, srv_wnd;    // их подтверждение/окно (host)

    // доставка южного сегмента в SOCKS-сокет с частичной записью
    unsigned char in_stg[MTCP_MSS];
    size_t in_stg_len, in_stg_off, in_stg_seglen;

    int syn_retries, data_retries, rto_ms;
    int64_t last_tx_ms, last_rx_ms;
    int64_t bytes_up, bytes_down;        // полезная нагрузка сессии (для журнала)
} MtcpSession;

static MtcpSession g_mtcp[MTCP_MAX];
static pthread_mutex_t g_mtcp_lock = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t g_mtcp_cond = PTHREAD_COND_INITIALIZER;
static uint32_t g_mtcp_isn = 0x20000000;
static uint32_t g_mtcp_gen = 1;
static int g_mtcp_socks_port = 40000;

/** Срез mtcp-стола под локом — для nativeStats()/секции [8]. */
static void mtcp_snapshot(int *act, int *syn, int *est) {
    *act = *syn = *est = 0;
    pthread_mutex_lock(&g_mtcp_lock);
    for (int i = 0; i < MTCP_MAX; i++) {
        if (!g_mtcp[i].active) continue;
        (*act)++;
        if (g_mtcp[i].state == MT_SYN_SENT) (*syn)++; else (*est)++;
    }
    pthread_mutex_unlock(&g_mtcp_lock);
}

/**
 * Подробный срез mtcp-сессий для секции [8]: одна строка на сессию,
 * `ip:port via state age_s srv= app= synR= datR= una= srvW=;`.
 * Отвечает на вопрос «почему соединение через туннель не поднимается»:
 * SYN-SENT с растущими synR = ответ сервера не приходит/не распознаётся.
 * Определение — после mtcp-модуля: нужны MtcpSession/g_mtcp_lock.
 */
JNIEXPORT jstring JNICALL
Java_app_duo_home_data_vpn_DuoVpnNative_nativeMtcpSessions(JNIEnv *env, jobject thiz) {
    (void)thiz;
    char buf[4096];
    size_t off = 0;
    buf[0] = '\0';
    int64_t now = now_ms();
    pthread_mutex_lock(&g_mtcp_lock);
    for (int i = 0; i < MTCP_MAX && off + 160 < sizeof(buf); i++) {
        const MtcpSession *s = &g_mtcp[i];
        if (!s->active) continue;
        unsigned char b[4];
        memcpy(b, &s->dst_ip, 4);
        int w = snprintf(buf + off, sizeof(buf) - off,
            "%u.%u.%u.%u:%u %s %s age=%lld srv=%d app=%d synR=%d datR=%d una=%zu/%zu srvW=%u; ",
            b[0], b[1], b[2], b[3], (unsigned)s->dst_port,
            s->via_tun ? "tun" : "socks",
            s->state == MT_SYN_SENT ? "syn" : "est",
            (long long)((now - s->last_rx_ms) / 1000),
            s->srv_syn_ok, s->app_syn_ok, s->syn_retries, s->data_retries,
            s->una_len, s->tx_pos, (unsigned)s->srv_wnd);
        if (w < 0 || (size_t)w >= sizeof(buf) - off) break;
        off += (size_t)w;
    }
    pthread_mutex_unlock(&g_mtcp_lock);
    return (*env)->NewStringUTF(env, buf);
}
// g_masque_enabled / g_masque_src_ip / g_masque_cls / g_masque_outbound_method
// объявлены вверху файла (используются в client_worker/startTunnel), здесь — инициализация.

// ---------- C→Kotlin: готовый IP-пакет в H2-туннель ----------
static void masque_emit(const unsigned char *pkt, size_t len) {
    if (!g_jvm || !g_masque_cls || !g_masque_outbound_method || len == 0) return;
    JNIEnv *env = NULL;
    int attached = 0;
    if ((*g_jvm)->GetEnv(g_jvm, (void **)&env, JNI_VERSION_1_6) != JNI_OK) {
        if ((*g_jvm)->AttachCurrentThread(g_jvm, &env, NULL) != 0) return;
        attached = 1;
    }
    jbyteArray arr = (*env)->NewByteArray(env, (jsize)len);
    if (arr != NULL) {
        (*env)->SetByteArrayRegion(env, arr, 0, (jsize)len, (const jbyte *)pkt);
        (*env)->CallStaticVoidMethod(env, g_masque_cls, g_masque_outbound_method, arr);
        if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
        (*env)->DeleteLocalRef(env, arr);
    }
    if (attached) (*g_jvm)->DetachCurrentThread(g_jvm);
}

// ---------- маршрут: чёрные дыры (Telegram DC) ----------
static int masque_route(uint32_t dst_n) {
    if (!g_masque_enabled || dst_n == 0) return 0;
    uint32_t ip = ntohl(dst_n);
    uint8_t b1 = (uint8_t)(ip >> 24);
    uint8_t b2 = (uint8_t)(ip >> 16);
    uint8_t b3 = (uint8_t)(ip >> 8);
    // --- Telegram DC (v0.8.5) ---
    if (b1 == 149 && b2 == 154) return 1;      // 149.154.160.0/20 ⊂ /16
    if (b1 == 91 && b2 == 108) {               // 91.108.{4..23,56..59}.x = /22-набор
        if (b3 >= 4 && b3 <= 23) return 1;
        if (b3 >= 56 && b3 <= 59) return 1;
    }
    // --- Meta: Instagram / Facebook (v0.8.6, режим «всё через WARP») ---
    if (b1 == 157 && b2 == 240) return 1;                           // 157.240.0.0/16
    if (b1 == 31 && b2 == 13 && b3 >= 64 && b3 <= 127) return 1;    // 31.13.64.0/18
    if (b1 == 185 && b2 == 60 && b3 >= 216 && b3 <= 219) return 1;  // 185.60.216.0/22
    if (b1 == 173 && b2 == 252 && b3 >= 64 && b3 <= 127) return 1;  // 173.252.64.0/18
    if (b1 == 129 && b2 == 134) return 1;                           // 129.134.0.0/16
    if (b1 == 57 && b2 >= 144 && b2 <= 147) return 1;               // 57.144.0.0/14
    if (b1 == 179 && b2 == 60 && b3 >= 192 && b3 <= 195) return 1;  // 179.60.192.0/22
    if (b1 == 163 && b2 == 70 && b3 >= 128) return 1;               // 163.70.128.0/17
    // --- YouTube / Google video (v0.8.6) ---
    if (b1 == 142 && b2 >= 250) return 1;                           // 142.250/251+ (/15+/14)
    if (b1 == 216 && b2 == 58 && b3 >= 192 && b3 <= 223) return 1;  // 216.58.192.0/19
    if (b1 == 172 && b2 == 217) return 1;                           // 172.217.0.0/16
    if (b1 == 172 && b2 == 253) return 1;                           // 172.253.0.0/16
    if (b1 == 74 && b2 == 125) return 1;                            // 74.125.0.0/16
    if (b1 == 173 && b2 == 194) return 1;                           // 173.194.0.0/16
    if (b1 == 35 && b2 == 190) return 1;                            // 35.190.0.0/16
    if (b1 == 64 && b2 == 233 && b3 >= 160 && b3 <= 191) return 1;  // 64.233.160.0/19
    if (b1 == 209 && b2 == 85 && b3 >= 128) return 1;               // 209.85.128.0/17
    if (b1 == 108 && b2 == 177 && b3 >= 8 && b3 <= 15) return 1;    // 108.177.8.0/21
    return 0;
}

// ---------- северный пакет: сборка + капсула ----------
static void mtcp_emit_north(const MtcpSession *s, uint32_t seq, uint32_t ack,
                            uint8_t flags, const void *pay, size_t len) {
    unsigned char buf[40 + MTCP_MSS];
    size_t total = build_ip_tcp(buf, sizeof(buf), g_masque_src_ip, s->dst_ip,
                                s->nport, s->dst_port, seq, ack, flags, pay, len);
    if (total > 0) masque_emit(buf, total);
}

// ---------- таблица сессий ----------
static int mtcp_find_app(uint32_t app_ip, uint16_t app_port,
                         uint32_t dst_ip, uint16_t dst_port) {
    for (int i = 0; i < MTCP_MAX; i++) {
        MtcpSession *s = &g_mtcp[i];
        if (s->active && s->app_ip == app_ip && s->app_port == app_port &&
            s->dst_ip == dst_ip && s->dst_port == dst_port) return i;
    }
    return -1;
}

static int mtcp_find_north(uint32_t src_ip, uint16_t src_port,
                           uint32_t dst_ip, uint16_t dst_port) {
    for (int i = 0; i < MTCP_MAX; i++) {
        MtcpSession *s = &g_mtcp[i];
        if (s->active && s->dst_ip == src_ip && s->dst_port == src_port &&
            g_masque_src_ip == dst_ip && s->nport == dst_port) return i;
    }
    return -1;
}

static int mtcp_alloc_locked(void) {
    for (int i = 0; i < MTCP_MAX; i++) {
        if (!g_mtcp[i].active) {
            memset(&g_mtcp[i], 0, sizeof(MtcpSession));
            g_mtcp[i].active = 1;
            g_mtcp[i].client_fd = -1;
            g_mtcp[i].gen = ++g_mtcp_gen;
            g_mtcp[i].rto_ms = MTCP_RTO_MS;
            return i;
        }
    }
    STAT_ADD(mtcp_full, 1);
    return -1;
}

/** Южный RST приложению (tun-сессии). Под lock. */
static void mtcp_rst_app_locked(const MtcpSession *s) {
    if (s->via_tun && g_tun_fd >= 0) {
        tun_write_ip_tcp(s->dst_ip, s->app_ip, s->dst_port, s->app_port,
                         s->s2c_nxt, s->s2c_rcv, 0x14 /*RST|ACK*/, NULL, 0);
    }
}

static void mtcp_close_locked(int idx, uint8_t jr_reason) {
    MtcpSession *s = &g_mtcp[idx];
    if (!s->active) return;
    mtcp_rst_app_locked(s);
    if (g_masque_enabled && g_masque_src_ip != 0) {
        mtcp_emit_north(s, s->data_seq + (uint32_t)s->tx_pos, s->c2s_rcv, 0x04, NULL, 0);
    }
    // Журнал masque-сессий: раньше судьба mtcp-соединений была невидима в [7]
    // (origin: tun-сессии — «[tun]», SOCKS — «[SOCKS]»; up/down — байты сессии).
    journal_record(s->via_tun ? 0 : 1, s->dst_ip, s->dst_port, "",
                   jr_reason, 0, 0, s->bytes_up, s->bytes_down);
    LOGI("duo-mtcp: close idx=%d reason=%u up=%lld down=%lld via_tun=%d",
         idx, jr_reason, (long long)s->bytes_up, (long long)s->bytes_down, s->via_tun);
    s->active = 0; // SOCKS-фд закрывает владелец-поток
    pthread_cond_broadcast(&g_mtcp_cond);
}

static void mtcp_session_close(int idx, uint8_t jr_reason) {
    pthread_mutex_lock(&g_mtcp_lock);
    mtcp_close_locked(idx, jr_reason);
    pthread_mutex_unlock(&g_mtcp_lock);
}

// ---------- северное окно / полезный груз ----------
/** Дослать неотправленное [tx_pos..una_len) в пределах окна сервера. Под lock. */
static void mtcp_tx_north_locked(MtcpSession *s) {
    if (!s->srv_syn_ok) return; // до SYN-ACK сервера ack=0 → сервер пришлёт RST
    size_t from = s->tx_pos;
    while (from < s->una_len &&
           s->data_seq + (uint32_t)from < s->srv_ack + s->srv_wnd) {
        size_t chunk = s->una_len - from;
        if (chunk > MTCP_MSS) chunk = MTCP_MSS;
        mtcp_emit_north(s, s->data_seq + (uint32_t)from, s->c2s_rcv, 0x18,
                        s->una + from, chunk);
        from += chunk;
    }
    if (from > s->tx_pos) {
        s->tx_pos = from;
        s->last_tx_ms = now_ms();
        s->data_retries = 0;
        s->rto_ms = MTCP_RTO_MS;
    }
}

/** Ретрансмит [0..tx_pos). Под lock. */
static void mtcp_rto_north_locked(MtcpSession *s) {
    size_t from = 0;
    while (from < s->tx_pos) {
        size_t chunk = s->tx_pos - from;
        if (chunk > MTCP_MSS) chunk = MTCP_MSS;
        mtcp_emit_north(s, s->data_seq + (uint32_t)from, s->c2s_rcv, 0x18,
                        s->una + from, chunk);
        from += chunk;
    }
    s->last_tx_ms = now_ms();
}

/**
 * Принять полезный груз от приложения на север. 0 — ок; -1 — окно забито
 * (пакет НЕ принят: вызывающий не шлёт ACK, приложение ретрансмитит).
 * Под lock.
 */
static int mtcp_queue_north_locked(MtcpSession *s, const unsigned char *data, size_t len) {
    if (s->una_len + len > MTCP_SND_BUF) return -1;
    memcpy(s->una + s->una_len, data, len);
    s->una_len += len;
    s->bytes_up += (int64_t)len;
    s->last_tx_ms = now_ms();
    mtcp_tx_north_locked(s);
    return 0;
}

/** ACK сервера → освобождение una. Под lock. */
static void mtcp_on_srv_ack_locked(MtcpSession *s, uint32_t ack, uint32_t wnd) {
    s->srv_wnd = wnd;
    if (ack > s->srv_ack && ack <= s->data_seq + (uint32_t)s->una_len) {
        uint32_t covered = ack - s->data_seq;
        if (covered > s->una_len) covered = (uint32_t)s->una_len;
        if (covered > 0) {
            s->una_len -= covered;
            memmove(s->una, s->una + covered, s->una_len);
            if (s->tx_pos >= covered) s->tx_pos -= covered;
            else s->tx_pos = 0;
            s->data_seq += covered;
            s->data_retries = 0;
            s->rto_ms = MTCP_RTO_MS;
            pthread_cond_broadcast(&g_mtcp_cond);
        }
        s->srv_ack = ack;
    }
    mtcp_tx_north_locked(s); // окно могло открыться
}

// ---------- пакет приложения → сессия (южный вход, duo_dispatch) ----------
static void mtcp_client_input(const unsigned char *pkt, size_t len) {
    int ihl = (pkt[0] & 0x0F) * 4;
    if (ihl < 20 || len < (size_t)ihl + 20) return;
    int ip_total = (pkt[2] << 8) | pkt[3];
    if (ip_total > (int)len) ip_total = (int)len;
    const unsigned char *t = pkt + ihl;
    int doff = (t[12] >> 4) * 4;
    if (doff < 20 || ihl + doff > ip_total) return;
    uint32_t src_ip, dst_ip;
    memcpy(&src_ip, pkt + 12, 4);
    memcpy(&dst_ip, pkt + 16, 4);
    uint16_t sport = (uint16_t)((t[0] << 8) | t[1]);
    uint16_t dport = (uint16_t)((t[2] << 8) | t[3]);
    uint32_t seq, ack;
    memcpy(&seq, t + 4, 4);
    seq = ntohl(seq);
    memcpy(&ack, t + 8, 4);
    ack = ntohl(ack);
    uint8_t flags = t[13];
    int payload_len = ip_total - ihl - doff;
    const unsigned char *payload = t + doff;

    pthread_mutex_lock(&g_mtcp_lock);
    int idx = mtcp_find_app(src_ip, sport, dst_ip, dport);
    if (idx < 0) {
        if ((flags & 0x02) && !(flags & 0x10)) {
            if (g_masque_src_ip == 0) { pthread_mutex_unlock(&g_mtcp_lock); return; }
            idx = mtcp_alloc_locked();
            if (idx < 0) {
                // таблица полна — RST приложению, чтобы не висело
                tun_write_ip_tcp(dst_ip, src_ip, dport, sport, 0, seq + 1, 0x14, NULL, 0);
                pthread_mutex_unlock(&g_mtcp_lock);
                LOGW("mtcp: таблица полна — RST");
                return;
            }
            MtcpSession *s = &g_mtcp[idx];
            s->via_tun = 1;
            s->app_ip = src_ip;
            s->app_port = sport;
            s->nport = sport; // северный src-порт = порт приложения
            s->dst_ip = dst_ip;
            s->dst_port = dport;
            s->app_isn = seq;
            s->our_srv_isn = g_mtcp_isn;
            g_mtcp_isn += 64000;
            s->our_cli_isn = g_mtcp_isn;
            g_mtcp_isn += 64000;
            s->s2c_nxt = s->our_srv_isn + 1;
            s->s2c_rcv = seq + 1;
            s->data_seq = s->our_cli_isn + 1;
            s->c2s_rcv = 0;
            s->srv_ack = s->our_cli_isn + 1;
            s->srv_wnd = 65535;
            s->state = MT_SYN_SENT;
            s->last_tx_ms = s->last_rx_ms = now_ms();
            // южный SYN-ACK приложению + северный SYN в капсулу
            tun_write_ip_tcp(dst_ip, src_ip, dport, sport,
                             s->our_srv_isn, s->s2c_rcv, 0x12, NULL, 0);
            mtcp_emit_north(s, s->our_cli_isn, 0, 0x02, NULL, 0);
            pthread_mutex_unlock(&g_mtcp_lock);
            return;
        }
        // сегмент без сессии — RST приложению (best effort)
        uint32_t r_ack = seq + (uint32_t)((flags & 0x02) ? 1 : 0) +
                         (uint32_t)((flags & 0x01) ? 1 : 0) + (uint32_t)(payload_len > 0 ? payload_len : 0);
        tun_write_ip_tcp(dst_ip, src_ip, dport, sport, ack, r_ack, 0x14, NULL, 0);
        pthread_mutex_unlock(&g_mtcp_lock);
        return;
    }

    MtcpSession *s = &g_mtcp[idx];
    s->last_rx_ms = now_ms();

    if (flags & 0x04) { // RST приложения
        mtcp_close_locked(idx, JR_RST);
        pthread_mutex_unlock(&g_mtcp_lock);
        return;
    }
    if ((flags & 0x02) && !(flags & 0x10) && s->state == MT_SYN_SENT) {
        tun_write_ip_tcp(dst_ip, src_ip, dport, sport,
                         s->our_srv_isn, s->s2c_rcv, 0x12, NULL, 0); // ретрансмит SYN-ACK
        pthread_mutex_unlock(&g_mtcp_lock);
        return;
    }
    if ((flags & 0x10) && !s->app_syn_ok && ack == s->our_srv_isn + 1) {
        s->app_syn_ok = 1;
        if (s->srv_syn_ok) s->state = MT_ESTABLISHED;
    }

    // данные от приложения: приняли → на север, затем ACK приложению
    if (payload_len > 0) {
        if (seq == s->s2c_rcv) {
            if (mtcp_queue_north_locked(s, payload, (size_t)payload_len) == 0) {
                s->s2c_rcv += (uint32_t)payload_len;
                tun_write_ip_tcp(dst_ip, src_ip, dport, sport,
                                 s->s2c_nxt, s->s2c_rcv, 0x10, NULL, 0);
            }
            // окно севера забито → без ACK: приложение ретрансмитит по своему RTO
        } else {
            tun_write_ip_tcp(dst_ip, src_ip, dport, sport,
                             s->s2c_nxt, s->s2c_rcv, 0x10, NULL, 0); // dup-ACK
        }
    }

    // FIN приложения (seq полезной нагрузки + 1)
    if ((flags & 0x01) && seq + (uint32_t)(payload_len > 0 ? payload_len : 0) == s->s2c_rcv) {
        s->s2c_rcv += 1;
        s->app_fin = 1;
        if (!s->fin_sent) {
            tun_write_ip_tcp(dst_ip, src_ip, dport, sport,
                             s->s2c_nxt, s->s2c_rcv, 0x11 /*FIN|ACK*/, NULL, 0);
            s->s2c_nxt += 1;
            s->fin_sent = 1;
        }
        tun_write_ip_tcp(dst_ip, src_ip, dport, sport,
                         s->s2c_nxt, s->s2c_rcv, 0x10, NULL, 0);
        if (s->app_fin && s->srv_fin && s->fin_sent) {
            mtcp_close_locked(idx, JR_FIN);
        }
    }
    pthread_mutex_unlock(&g_mtcp_lock);
}

// ---------- капсула от сервера → приложение (tun-вход masquePacket) ----------
static void mtcp_tunnel_input(const unsigned char *pkt, size_t len) {
    int ihl = (pkt[0] & 0x0F) * 4;
    if (ihl < 20 || len < (size_t)ihl + 20 || (pkt[9] & 0x0F) != 6) return;
    int ip_total = (pkt[2] << 8) | pkt[3];
    if (ip_total > (int)len) ip_total = (int)len;
    const unsigned char *t = pkt + ihl;
    int doff = (t[12] >> 4) * 4;
    if (doff < 20 || ihl + doff > ip_total) return;
    uint32_t src_ip, dst_ip;
    memcpy(&src_ip, pkt + 12, 4);
    memcpy(&dst_ip, pkt + 16, 4);
    uint16_t sport = (uint16_t)((t[0] << 8) | t[1]);
    uint16_t dport = (uint16_t)((t[2] << 8) | t[3]);
    uint32_t seq, ack;
    memcpy(&seq, t + 4, 4);
    seq = ntohl(seq);
    memcpy(&ack, t + 8, 4);
    ack = ntohl(ack);
    uint8_t flags = t[13];
    uint32_t wnd = (uint32_t)((t[14] << 8) | t[15]);
    int payload_len = ip_total - ihl - doff;
    const unsigned char *payload = t + doff;

    pthread_mutex_lock(&g_mtcp_lock);
    int idx = mtcp_find_north(src_ip, sport, dst_ip, dport);
    if (idx < 0) {
        STAT_ADD(mtcp_unmatched, 1);
        // нет сессии (закрыта) — RST в ответ, чтобы сервер не ретрансмитил
        if (!(flags & 0x04)) {
            mtcp_emit_north(&(MtcpSession){ .dst_ip = src_ip, .dst_port = sport,
                                            .nport = dport },
                            ack, seq + (uint32_t)payload_len +
 ((flags & 0x02) ? 1 : 0) + ((flags & 0x01) ? 1 : 0),
                            0x04, NULL, 0);
        }
        pthread_mutex_unlock(&g_mtcp_lock);
        return;
    }

    MtcpSession *s = &g_mtcp[idx];
    s->last_rx_ms = now_ms();

    if (flags & 0x04) { // RST сервера
        mtcp_close_locked(idx, JR_RST);
        pthread_mutex_unlock(&g_mtcp_lock);
        return;
    }

    // SYN-ACK сервера: открываем северное направление
    if ((flags & 0x02) && (flags & 0x10) && !s->srv_syn_ok) {
        if (ack == s->our_cli_isn + 1) {
            s->srv_syn_ok = 1;
            s->c2s_rcv = seq + 1;
            s->srv_ack = ack;
            s->srv_wnd = wnd ? wnd : 65535;
            if (s->app_syn_ok) s->state = MT_ESTABLISHED;
            mtcp_emit_north(s, s->data_seq + (uint32_t)s->tx_pos, s->c2s_rcv, 0x10, NULL, 0);
            mtcp_tx_north_locked(s); // хвост, накопленный до SYN-ACK
        }
        pthread_mutex_unlock(&g_mtcp_lock);
        return;
    }

    if (flags & 0x10) mtcp_on_srv_ack_locked(s, ack, wnd);

    // данные сервера → приложению
    if (payload_len > 0) {
        if (seq == s->c2s_rcv) {
            int delivered = 0;
            if (s->via_tun) {
                tun_write_ip_tcp(s->dst_ip, s->app_ip, s->dst_port, s->app_port,
                                 s->s2c_nxt, s->s2c_rcv, 0x18, payload, (size_t)payload_len);
                s->s2c_nxt += (uint32_t)payload_len;
                delivered = 1;
            } else {
                // SOCKS: если хвост предыдущего сегмента не дописан — не принимаем
                if (s->in_stg_len > 0) {
                    int ok = 1;
                    while (s->in_stg_off < s->in_stg_len) {
                        ssize_t w = write(s->client_fd, s->in_stg + s->in_stg_off,
                                          s->in_stg_len - s->in_stg_off);
                        if (w <= 0) { ok = 0; break; }
                        s->in_stg_off += (size_t)w;
                    }
                    if (ok) {
                        s->c2s_rcv += (uint32_t)s->in_stg_seglen;
                        s->in_stg_len = s->in_stg_off = s->in_stg_seglen = 0;
                        mtcp_emit_north(s, s->data_seq + (uint32_t)s->tx_pos,
                                        s->c2s_rcv, 0x10, NULL, 0);
                    }
                    // входящий ретрансмит того же сегмента — не трогаем (dup)
                    pthread_mutex_unlock(&g_mtcp_lock);
                    return;
                }
                ssize_t w = write(s->client_fd, payload, (size_t)payload_len);
                if (w == payload_len) {
                    s->c2s_rcv += (uint32_t)payload_len;
                    delivered = 1;
                } else if (w > 0) {
                    memcpy(s->in_stg, payload + w, (size_t)(payload_len - w));
                    s->in_stg_len = s->in_stg_off = 0;
                    s->in_stg_len = (size_t)(payload_len - w);
                    s->in_stg_seglen = (size_t)payload_len;
                    // частично: не двигаем c2s_rcv, не ACK-им — ретрансмит доработает
                }
                // w <= 0 (таймаут SO_SNDTIMEO): не приняли, ждём ретрансмита
            }
            if (delivered) {
                s->bytes_down += (int64_t)payload_len;
                mtcp_emit_north(s, s->data_seq + (uint32_t)s->tx_pos,
                                s->c2s_rcv, 0x10, NULL, 0);
            }
        } else {
            mtcp_emit_north(s, s->data_seq + (uint32_t)s->tx_pos,
                            s->c2s_rcv, 0x10, NULL, 0); // dup/out-of-order
        }
    }

    // FIN сервера
    if ((flags & 0x01) && seq + (uint32_t)(payload_len > 0 ? payload_len : 0) == s->c2s_rcv) {
        s->c2s_rcv += 1;
        s->srv_fin = 1;
        mtcp_emit_north(s, s->data_seq + (uint32_t)s->tx_pos, s->c2s_rcv, 0x10, NULL, 0);
        if (s->via_tun) {
            if (!s->fin_sent) {
                tun_write_ip_tcp(s->dst_ip, s->app_ip, s->dst_port, s->app_port,
                                 s->s2c_nxt, s->s2c_rcv, 0x11, NULL, 0);
                s->s2c_nxt += 1;
                s->fin_sent = 1;
            }
        } else if (s->client_fd >= 0) {
            shutdown(s->client_fd, SHUT_WR);
        }
        if (s->app_fin && s->srv_fin && s->fin_sent) {
            mtcp_close_locked(idx, JR_FIN);
        }
    }
    pthread_mutex_unlock(&g_mtcp_lock);
    mtcp_tick(); // RTO после входящего события
}

// ---------- SOCKS-сессия (клиент 127.0.0.1:10808 → mtcp) ----------
static int mtcp_open_socks(uint32_t dst_n, uint16_t dst_port_host) {
    if (!g_masque_enabled || g_masque_src_ip == 0 || dst_n == 0) return -1;
    pthread_mutex_lock(&g_mtcp_lock);
    int idx = mtcp_alloc_locked();
    if (idx < 0) {
        pthread_mutex_unlock(&g_mtcp_lock);
        return -1;
    }
    MtcpSession *s = &g_mtcp[idx];
    s->via_tun = 0;
    s->app_ip = htonl(0xC0000201); // 192.0.2.1 — синтетический клиент (TEST-NET)
    s->app_port = (uint16_t)(40000 + (g_mtcp_socks_port++ % 20000));
    s->nport = s->app_port;
    s->dst_ip = dst_n;
    s->dst_port = dst_port_host;
    s->our_srv_isn = 0;
    s->our_cli_isn = g_mtcp_isn;
    g_mtcp_isn += 64000;
    s->data_seq = s->our_cli_isn + 1;
    s->c2s_rcv = 0;
    s->srv_ack = s->our_cli_isn + 1;
    s->srv_wnd = 65535;
    s->state = MT_SYN_SENT;
    s->last_tx_ms = s->last_rx_ms = now_ms();
    mtcp_emit_north(s, s->our_cli_isn, 0, 0x02, NULL, 0);
    pthread_mutex_unlock(&g_mtcp_lock);
    return idx;
}

/** Привязать клиентский SOCKS-фд: южные данные (сервер→клиент) пишутся в него.
 *  Без этого у socks-сессий оставался client_fd=-1 из alloc и write() в никуда:
 *  блокчек получал CH, но ответ сервера не доходил (↓0 в [7]). */
static void mtcp_attach_client_fd(int idx, int fd) {
    if (idx < 0 || idx >= MTCP_MAX) return;
    pthread_mutex_lock(&g_mtcp_lock);
    if (g_mtcp[idx].active) g_mtcp[idx].client_fd = fd;
    pthread_mutex_unlock(&g_mtcp_lock);
}

/** Данные SOCKS-клиента → север. Может ждать окно (свой поток). 0/-1. */
static int mtcp_send_from_app(int sess, uint32_t app_ip, uint16_t app_port,
                              const unsigned char *data, size_t len) {
    pthread_mutex_lock(&g_mtcp_lock);
    if (sess < 0 || sess >= MTCP_MAX || !g_mtcp[sess].active ||
        g_mtcp[sess].app_ip != app_ip || g_mtcp[sess].app_port != app_port) {
        LOGI("duo-mtcp: send_from_app sess=%d active=%d ip=%08x≠%08x port=%u≠%u len=%zu",
             sess, (sess >= 0 && sess < MTCP_MAX) ? g_mtcp[sess].active : -1,
             (sess >= 0 && sess < MTCP_MAX) ? g_mtcp[sess].app_ip : 0, app_ip,
             (sess >= 0 && sess < MTCP_MAX) ? g_mtcp[sess].app_port : 0, app_port, len);
        pthread_mutex_unlock(&g_mtcp_lock);
        return -1;
    }
    MtcpSession *s = &g_mtcp[sess];
    uint32_t gen = s->gen;
    int rc = -1;
    for (;;) {
        if (!s->active || s->gen != gen || !g_is_running) break;
        if (s->una_len + len <= MTCP_SND_BUF) {
            memcpy(s->una + s->una_len, data, len);
            s->una_len += len;
            s->last_tx_ms = now_ms();
            mtcp_tx_north_locked(s);
            rc = 0;
            break;
        }
        // окно забито — ждём ACK сервера (max 2 с)
        struct timespec ts;
        clock_gettime(CLOCK_REALTIME, &ts);
        ts.tv_nsec += 2000000000;
        if (ts.tv_nsec >= 1000000000) { ts.tv_sec += 1; ts.tv_nsec -= 1000000000; }
        pthread_cond_timedwait(&g_mtcp_cond, &g_mtcp_lock, &ts);
    }
    pthread_mutex_unlock(&g_mtcp_lock);
    return rc;
}

/** Цикл обмена SOCKS-клиент ↔ mtcp-сессия; -1 — сессия мертва. */
static int mtcp_socks_loop(int fd, int sess) {
    unsigned char buf[BUFFER_SIZE];
    uint32_t app_ip = 0;
    uint16_t app_port = 0;
    int first_rx = 1;
    pthread_mutex_lock(&g_mtcp_lock);
    if (sess >= 0 && sess < MTCP_MAX && g_mtcp[sess].active) {
        app_ip = g_mtcp[sess].app_ip;
        app_port = g_mtcp[sess].app_port;
    } else {
        pthread_mutex_unlock(&g_mtcp_lock);
        return -1;
    }
    pthread_mutex_unlock(&g_mtcp_lock);

    // recv с таймаутом вместо select() (v0.8.6): на принятом SOCKS-фде select
    // не замечал ClientHello клиента — сессия висела до EOF с ↑0 в [7], хотя
    // запись блокчека проходила («таймаут TLS 4009мс» = CH ушёл, ответа нет).
    // Direct-ветка читает блокирующим recv и работает (↑253) — берём ту же схему.
    struct timeval rcvto = { .tv_sec = 1, .tv_usec = 0 };
    setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &rcvto, sizeof(rcvto));
    int64_t rx_total = 0;

    while (g_is_running) {
        pthread_mutex_lock(&g_mtcp_lock);
        int alive = (sess >= 0 && sess < MTCP_MAX && g_mtcp[sess].active &&
                     g_mtcp[sess].app_ip == app_ip && g_mtcp[sess].app_port == app_port);
        pthread_mutex_unlock(&g_mtcp_lock);
        if (!alive) {
            LOGI("duo-mtcp: socks fd=%d сессия мертва, принято %lld", fd, (long long)rx_total);
            return -1;
        }

        ssize_t n = recv(fd, buf, sizeof(buf), 0);
        if (n < 0) {
            if (errno == EAGAIN || errno == EWOULDBLOCK || errno == EINTR) {
                mtcp_tick(); // таймаут 1 с — RTO сессий, пока простаиваем
                continue;
            }
            LOGI("duo-mtcp: socks fd=%d recv ошибка errno=%d (принято %lld)",
                 fd, errno, (long long)rx_total);
            return -1;
        }
        if (n == 0) {
            LOGI("duo-mtcp: socks fd=%d клиент закрыл, принято %lld", fd, (long long)rx_total);
            return -1;
        }
        rx_total += n;
        if (first_rx) {
            first_rx = 0;
            LOGI("duo-mtcp: socks fd=%d первый recv=%zd", fd, n);
        }
        if (mtcp_send_from_app(sess, app_ip, app_port, buf, (size_t)n) < 0) {
            LOGI("duo-mtcp: socks fd=%d send_from_app отказал на %zd байт", fd, n);
            return -1;
        }
    }
    return -1;
}

// ---------- тики: RTO SYN/данных, простой ----------
static void mtcp_tick(void) {
    int64_t now = now_ms();
    pthread_mutex_lock(&g_mtcp_lock);
    for (int i = 0; i < MTCP_MAX; i++) {
        MtcpSession *s = &g_mtcp[i];
        if (!s->active) continue;
        if (now - s->last_rx_ms > MTCP_IDLE_MS && now - s->last_tx_ms > MTCP_IDLE_MS) {
            mtcp_close_locked(i, JR_IDLE);
            continue;
        }
        if (!s->srv_syn_ok) {
            if (now - s->last_tx_ms >= s->rto_ms) {
                if (++s->syn_retries > MTCP_RETRIES) {
                    mtcp_close_locked(i, JR_CONNECT_FAIL);
                    continue;
                }
                mtcp_emit_north(s, s->our_cli_isn, 0, 0x02, NULL, 0);
                s->last_tx_ms = now;
                s->rto_ms = s->rto_ms * 2;
                if (s->rto_ms > MTCP_RTO_MAX_MS) s->rto_ms = MTCP_RTO_MAX_MS;
            }
            continue;
        }
        if (s->una_len > 0 && now - s->last_tx_ms >= s->rto_ms) {
            if (s->tx_pos > 0 && ++s->data_retries > MTCP_RETRIES) {
                mtcp_close_locked(i, JR_RST);
                continue;
            }
            if (s->tx_pos > 0) mtcp_rto_north_locked(s);
            mtcp_tx_north_locked(s);
            s->last_tx_ms = now;
            s->rto_ms = s->rto_ms * 2;
            if (s->rto_ms > MTCP_RTO_MAX_MS) s->rto_ms = MTCP_RTO_MAX_MS;
        }
    }
    pthread_mutex_unlock(&g_mtcp_lock);
}

static void masque_reset_all(void) {
    pthread_mutex_lock(&g_mtcp_lock);
    for (int i = 0; i < MTCP_MAX; i++) {
        if (g_mtcp[i].active) mtcp_close_locked(i, JR_STOP);
    }
    pthread_mutex_unlock(&g_mtcp_lock);
}

// ------------------------------------------------------------ JNI: мост Kotlin↔mtcp

/** H2-туннель доставил IP-пакет от Cloudflare (Kotlin-поток). */
JNIEXPORT void JNICALL
Java_app_duo_home_data_vpn_DuoVpnNative_masquePacket(JNIEnv *env, jobject thiz, jbyteArray arr) {
    (void)thiz;
    if (arr == NULL) return;
    jsize len = (*env)->GetArrayLength(env, arr);
    if (len <= 0 || len > 4096) return; // IP-пакет ≤ MTU 1280 (+запас)
    unsigned char buf[4096];
    (*env)->GetByteArrayRegion(env, arr, 0, len, (jbyte *)buf);
    mtcp_tunnel_input(buf, (size_t)len);
}

/** Включить/выключить маршрутизацию чёрных дыр в WARP-туннель; src_v4 — туннельный IP. */
JNIEXPORT void JNICALL
Java_app_duo_home_data_vpn_DuoVpnNative_configureMasque(JNIEnv *env, jobject thiz,
                                                        jboolean enabled, jstring src_v4) {
    (void)thiz;
    if (enabled && src_v4 != NULL) {
        const char *s = (*env)->GetStringUTFChars(env, src_v4, NULL);
        struct in_addr a;
        int ok = (s != NULL && inet_pton(AF_INET, s, &a) == 1);
        if (s != NULL) (*env)->ReleaseStringUTFChars(env, src_v4, s);
        if (!ok) {
            LOGW("configureMasque: плохой туннельный IP");
            return;
        }
        masque_reset_all(); // свежий туннель — старые сессии мертвы
        g_masque_src_ip = a.s_addr;
        __atomic_store_n(&g_masque_enabled, 1, __ATOMIC_RELAXED);
        LOGI("MASQUE enabled, src %s", inet_ntoa(a));
    } else {
        __atomic_store_n(&g_masque_enabled, 0, __ATOMIC_RELAXED);
        masque_reset_all();
        g_masque_src_ip = 0;
        LOGI("MASQUE disabled");
    }
}
