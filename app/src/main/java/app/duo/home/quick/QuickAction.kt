package app.duo.home.quick

import android.content.Context
import android.content.Intent

/**
 * Быстрые действия Duo, доступные вне приложения: плитки шторки, виджет, аппаратная кнопка.
 * Каждое открывает [QuickActionActivity] — маленькое окно поверх любого приложения.
 */
enum class QuickAction(val id: String, val emoji: String, val title: String, val subtitle: String) {
    STATUS("status", "💬", "Статус", "Дома · Еду домой · В магазине…"),
    QUICK_ADD("add", "➕", "Быстро добавить", "Задача или покупка одной строкой"),
    CAPTURE("capture", "📋", "Захват буфера", "Ссылка или промокод из буфера обмена"),
    ;

    fun intent(context: Context): Intent = Intent(context, QuickActionActivity::class.java)
        .setAction("app.duo.home.quick.$id")
        .putExtra(QuickActionActivity.EXTRA_ACTION, id)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_HISTORY)

    companion object {
        fun byId(id: String?): QuickAction = entries.firstOrNull { it.id == id } ?: STATUS
    }
}
