package app.duo.home.vpn

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 3 режима раздела «VPN». */
enum class VpnMode(val id: String, val title: String, val emoji: String, val subtitle: String) {
    /** По умолчанию: tun + системный HTTP-прокси + нативный C-движок (libduovpn). */
    SMART(
        id = "smart",
        title = "Всё сразу (Умный режим)",
        emoji = "🌟",
        subtitle = "Полный стек: обход ТСПУ, Telegram без смены IP, QUIC выключен",
    ),

    /** Только локальные прокси — системный трафик не перехватывается. */
    TURBO(
        id = "turbo",
        title = "Турбо без смены IP",
        emoji = "🎬",
        subtitle = "Локальные прокси: YouTube + Telegram WS, туннель не поднимается",
    ),

    /** Семейный конфиг синхронизируется через Firestore + FamilyCrypto. */
    FAMILY(
        id = "family",
        title = "Семейный ключ",
        emoji = "👨‍👩‍👧",
        subtitle = "Конфиг синхронизируется с партнёром через Firestore",
    );

    companion object {
        fun byId(id: String?): VpnMode = entries.firstOrNull { it.id == id } ?: SMART
    }
}

/**
 * Общий конфиг семьи: `families/{familyId}/vpn/sharedConfig` → поле `payload`
 * (JSON, зашифрованный существующим `FamilyCrypto` — AES-256-GCM).
 */
@Serializable
data class FamilyVpnConfig(
    val mode: String = VpnMode.SMART.id,
    val strategy: String = "tls_record_split",
    val updatedAt: Long = 0L,
    val updatedBy: String = "",
) {
    fun encode(): String = json.encodeToString(this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(raw: String): FamilyVpnConfig? = runCatching {
            json.decodeFromString<FamilyVpnConfig>(raw)
        }.getOrNull()
    }
}
