package app.duo.home.core.parcel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Allowlist приложений для посылок из уведомлений (решение владельца 25.12.2026):
 * RuStore/игры/мессенджеры в посылки не разбираются, известные сервисы — разбираются.
 */
class ParcelAppsTest {

    @Test
    fun `known packages are delivery apps`() {
        assertTrue(ParcelApps.isDeliveryApp("ru.ozon.app.android", "Ozon"))
        assertTrue(ParcelApps.isDeliveryApp("ru.wildberries.ru", "Wildberries"))
        assertTrue(ParcelApps.isDeliveryApp("ru.yandex.market", "Яндекс Маркет"))
        // Пакет решает сам по себе, даже если название не распозналось.
        assertTrue(ParcelApps.isDeliveryApp("ru.ozon.app.android", "???"))
    }

    @Test
    fun `brand labels are delivery apps`() {
        assertTrue(ParcelApps.isDeliveryApp("com.example.shop", "Ozon"))
        assertTrue(ParcelApps.isDeliveryApp("com.example.shop", "Wildberries"))
        assertTrue(ParcelApps.isDeliveryApp("com.example.shop", "WB")) // короткое имя — точное равенство
        assertTrue(ParcelApps.isDeliveryApp("com.example.shop", "СДЭК"))
        assertTrue(ParcelApps.isDeliveryApp("com.example.shop", "Boxberry"))
        assertTrue(ParcelApps.isDeliveryApp("com.example.shop", "Почта России"))
        assertTrue(ParcelApps.isDeliveryApp("com.example.shop", "5Post"))
        assertTrue(ParcelApps.isDeliveryApp("com.example.shop", "Яндекс Маркет"))
    }

    @Test
    fun `stores games and messengers are not delivery apps`() {
        assertFalse(ParcelApps.isDeliveryApp("ru.rustore", "RuStore"))
        assertFalse(ParcelApps.isDeliveryApp("org.telegram.messenger", "Telegram"))
        assertFalse(ParcelApps.isDeliveryApp("com.example.game", "Galaxy Racing"))
        // «wb» внутри чужого названия не срабатывает (короткий токен — только целиком).
        assertFalse(ParcelApps.isDeliveryApp("com.example.tools", "Some WB Tools"))
        // Зонтичный «Яндекс» без «Маркет» — не посёлочный источник.
        assertFalse(ParcelApps.isDeliveryApp("ru.yandex.yandex", "Яндекс"))
        assertFalse(ParcelApps.isDeliveryApp("", ""))
    }
}
