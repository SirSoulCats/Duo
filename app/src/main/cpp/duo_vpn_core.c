// Duo Native VPN Core (libduovpn.so) — SOCKS5 + HTTP CONNECT прокси с DPI-desync
// и TUN reader, который дропает QUIC (UDP 443). POSIX sockets + pthreads, zero GC.
//
// Отличия от первоначальной спеки (исправленные баги):
//  - резолв доменов через getaddrinfo (inet_pton не понимает DNS-имена — без этого
//    SOCKS5 CONNECT к домену всегда проваливался, включая собственный диагностический тест);
//  - поддержка HTTP CONNECT на том же порту 10808 (системный Android-прокси из
//    VpnService.Builder.setHttpProxy шлёт HTTP, а не SOCKS5);
//  - send() заменён на send_all() (частичная отправка рвёт протокол);
//  - select()-таймаут не рвёт простаивающее соединение (keep-alive Telegram);
//  - парсинг SOCKS5-запроса с проверками границ буфера.
#include <jni.h>
#include <string.h>
#include <stdio.h>
#include <stdlib.h>
#include <unistd.h>
#include <pthread.h>
#include <fcntl.h>
#include <errno.h>
#include <netdb.h>
#include <sys/socket.h>
#include <sys/types.h>
#include <sys/select.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <netinet/ip.h>
#include <arpa/inet.h>
#include <android/log.h>

#define TAG "DuoVpnNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

#define PROXY_PORT 10808
#define BUFFER_SIZE 32768

static JavaVM *g_jvm = NULL;
static jobject g_vpn_service_obj = NULL;
static jmethodID g_protect_method = NULL;

static volatile int g_is_running = 0;
static int g_tun_fd = -1;
static int g_strategy = 0; // 0 = OOB_URGENT_DESYNC, 1 = TLS_RECORD_SPLIT, 2 = TCP_SPLIT
static int g_server_sock = -1;
static pthread_t g_server_thread;
static pthread_t g_tun_thread;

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

// Apply DPI Desynchronization on Outbound Socket
static void apply_desync(int sock, const unsigned char *buf, size_t len) {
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
    // Default / MTProto 2-byte split
    size_t split = len > 2 ? 2 : len;
    send_all(sock, buf, split);
    if (len > split) {
        usleep(10000);
        send_all(sock, buf + split, len - split);
    }
}

/**
 * Защищённый (`VpnService.protect(fd)`) прямой TCP-коннект к цели:
 * IP-литерал или DNS-имя (getaddrinfo). -1 — не удалось.
 */
static int connect_target(const char *host, int port) {
    char portstr[16];
    snprintf(portstr, sizeof(portstr), "%d", port);

    struct addrinfo hints;
    struct addrinfo *res = NULL;
    memset(&hints, 0, sizeof(hints));
    hints.ai_family = AF_INET; // SOCKS5-путь спеки: IPv4 и домены
    hints.ai_socktype = SOCK_STREAM;
    if (getaddrinfo(host, portstr, &hints, &res) != 0 || res == NULL) {
        LOGE("resolve failed: %s:%d", host, port);
        return -1;
    }

    int fd = socket(AF_INET, SOCK_STREAM, 0);
    if (fd < 0) {
        freeaddrinfo(res);
        return -1;
    }
    protect_socket(fd);

    int flag = 1;
    setsockopt(fd, IPPROTO_TCP, TCP_NODELAY, (char *)&flag, sizeof(int));

    int rc = connect(fd, res->ai_addr, res->ai_addrlen);
    freeaddrinfo(res);
    if (rc < 0) {
        close(fd);
        return -1;
    }
    return fd;
}

typedef struct {
    int client_fd;
} client_ctx_t;

/** Двунаправленный пайп «клиент ↔ удалённый»; простой не рвёт соединение (keep-alive). */
static void pipe_fds(int client_fd, int remote_fd) {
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
        if (sel == 0) continue; // таймаут — ждём дальше, не закрываем

        ssize_t n;
        if (FD_ISSET(client_fd, &fds)) {
            n = recv(client_fd, buf, BUFFER_SIZE, 0);
            if (n <= 0) break;
            if (send_all(remote_fd, buf, (size_t)n) < 0) break;
        }
        if (FD_ISSET(remote_fd, &fds)) {
            n = recv(remote_fd, buf, BUFFER_SIZE, 0);
            if (n <= 0) break;
            if (send_all(client_fd, buf, (size_t)n) < 0) break;
        }
    }
}

/**
 * Разбор строки «CONNECT host:port HTTP/1.1» из накопленных байтов [0, hl).
 * dest_ip/dest_port заполняются при успехе; 0 — строка ещё не completa/ошибка.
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
    if (le >= sizeof(line)) return -1; // аномально длинная строка — не парсим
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

/** Есть ли конец заголовков «\r\n\r\n» в байтах [0, hl). */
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
        if (n < 4 || buf[1] != 0x01) { // CONNECT command only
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

    // 2. Connect to remote target with socket protection
    int remote_fd = connect_target(dest_ip, dest_port);
    if (remote_fd < 0) {
        if (is_http) {
            send_all(client_fd, "HTTP/1.1 502 Bad Gateway\r\n\r\n", 28);
        } else {
            send_all(client_fd, "\x05\x05\x00\x01\x00\x00\x00\x00\x00\x00", 10); // Refused
        }
        close(client_fd);
        return NULL;
    }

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

    // Bi-directional pipe
    pipe_fds(client_fd, remote_fd);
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
        LOGE("Failed to bind native proxy port %d", PROXY_PORT);
        close(g_server_sock);
        g_server_sock = -1;
        return NULL;
    }

    listen(g_server_sock, 128);
    LOGI("Native DPI SOCKS5 Engine running on 127.0.0.1:%d", PROXY_PORT);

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

static void *tun_reader_thread(void *arg) {
    (void)arg;
    unsigned char buf[BUFFER_SIZE];
    LOGI("Native TUN reader started on fd %d", g_tun_fd);

    while (g_is_running && g_tun_fd >= 0) {
        ssize_t n = read(g_tun_fd, buf, BUFFER_SIZE);
        if (n <= 0) break;

        // Inspect IPv4 Packet
        if ((buf[0] >> 4) == 4 && n >= 20) {
            int proto = buf[9];
            int ihl = (buf[0] & 0x0F) * 4;

            // Drop UDP 443 (QUIC)
            if (proto == 17 && n >= ihl + 8) {
                int dst_port = (buf[ihl + 2] << 8) | buf[ihl + 3];
                if (dst_port == 443) {
                    continue; // Drop QUIC to force TCP fallback!
                }
            }
        }
        // Остальные пакеты читаются и отбрасываются: TCP идёт через системный
        // HTTP-прокси (10808) и SOCKS5 Telegram, DNS-запросы Duo — вне tun0.
    }
    LOGI("Native TUN reader stopped");
    return NULL;
}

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

    LOGI("Duo Native VPN Engine Started with strategy %d", strategy);
    return 1;
}

JNIEXPORT jint JNICALL
Java_app_duo_home_data_vpn_DuoVpnNative_stopTunnel(JNIEnv *env, jobject thiz) {
    (void)env;
    (void)thiz;
    if (!g_is_running) return 0;
    g_is_running = 0;

    if (g_server_sock >= 0) {
        close(g_server_sock); // разблокирует accept() в server-потоке
        g_server_sock = -1;
    }
    if (g_tun_fd >= 0) {
        close(g_tun_fd); // разблокирует read() в tun-потоке
        g_tun_fd = -1;
    }
    // GlobalRef намеренно НЕ удаляем здесь: отсоединённые client-потоки ещё могут
    // звать protect() в течение секунд после остановки. Ссылка освобождается при
    // следующем startTunnel (там есть DeleteGlobalRef) или при смерти процесса.

    LOGI("Duo Native VPN Engine Stopped");
    return 1;
}

JNIEXPORT jboolean JNICALL
Java_app_duo_home_data_vpn_DuoVpnNative_isTunnelRunning(JNIEnv *env, jobject thiz) {
    (void)env;
    (void)thiz;
    return g_is_running ? JNI_TRUE : JNI_FALSE;
}
