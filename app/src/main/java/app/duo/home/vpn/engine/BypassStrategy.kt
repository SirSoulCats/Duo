package app.duo.home.vpn.engine

/**
 * 5 стратегий обхода ТСПУ для TLS 1.3: каждая по-сему «ломает» сигнатуру DPI,
 * оставляя трафик валидным для настоящего сервера.
 */
enum class BypassStrategy(val id: String, val title: String, val hint: String) {
    /** Один TLS Record → два валидных Record с разрезом посередине SNI-домена. */
    TLS_RECORD_SPLIT("tls_record_split", "Разрез TLS-записи", "ClientHello режется на две валидные записи посередине SNI"),

    /** ClientHello уходит четырьмя TCP-сегментами с паузами. */
    TCP_MULTI_SPLIT("tcp_multi_split", "Мульти-разрыв TCP", "Один ClientHello — четыре TCP-сегмента с паузами"),

    /** Первый байт уходит с флагом URG (out-of-band), сбивая счётчики DPI. */
    OOB_URGENT_DESYNC("oob_urgent", "Срочный OOB-разрыв", "Первый байт отправляется вне очереди (URG)"),

    /** Поток режется на куски по 8 байт. */
    CHUNKED_8B("chunked_8b", "Чанки по 8 байт", "Первые байты уходят кусками по 8 байт"),

    /** DNS только через чистый DoH + разрез записи. */
    DOH_RECORD_SPLIT("doh_record_split", "DoH + разрез записи", "Домен резолвится через 1.1.1.1, дальше — разрез записи");

    companion object {
        fun byId(id: String?): BypassStrategy = entries.firstOrNull { it.id == id } ?: TLS_RECORD_SPLIT
    }
}
