package app.duo.home.core.parcel

/**
 * Какие приложения вправе порождать посылки из своих уведомлений.
 *
 * Решение владельца 25.12.2026: ужесточённый парсер + фильтр приложений. Раньше слушатель
 * разбирал пуши вообще всех приложений, и любое 13-значное число (id в RuStore, номер заказа
 * маркетплейса) или «обновление доступно» создавали «посылку» со статусом «забрать»,
 * уведомлением себе и тыком партнёру.
 *
 * Совпадение — по пакету (точные ID уверенно известных приложений) **или** по брендовому
 * токену в названии: название переживает смену пакета (СДЭК, Boxberry, 5Post…), пакет точнее
 * названия. Короткие токены («wb») матчим только по полному равенству названия, чтобы не
 * ловить случайные слова. СМС-путь фильтром не ограничен: там отправитель — номер/имя, а не
 * приложение, и его по-прежнему стережёт настройка «СМС от магазинов».
 */
object ParcelApps {

    private val packages = setOf(
        "ru.ozon.app.android", // Ozon
        "ru.wildberries.ru", // Wildberries
        "ru.yandex.market", // Яндекс Маркет
        "com.alibaba.aliexpresshd", // AliExpress
    )

    private val labelTokens = listOf(
        "ozon", "озон",
        "wildberries", "вайлдберриз", "wb",
        "яндекс маркет", "yandex market",
        "сдэк", "cdek",
        "boxberry", "боксберри",
        "почта россии", "почта росси",
        "5post",
        "пэк",
        "деловые линии",
        "lamoda", "ламода",
        "мегамаркет", "megamarket",
        "aliexpress", "алиэкспресс",
        "dpd",
    )

    fun isDeliveryApp(packageName: String, appLabel: String): Boolean {
        if (packageName in packages) return true
        val label = appLabel.lowercase()
        if (label.isBlank()) return false
        return labelTokens.any { token ->
            if (token.length >= 4) token in label else label == token
        }
    }
}
