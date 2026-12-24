package app.duo.home.data.preferences

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * Б3 (фидбек 24.12.2026): настройка «Спрашивать, кто выполнил?» («Забота»).
 *
 * Регрессия: значение читалось в `TasksViewModel`/`DashboardViewModel` через
 * осиротевшую `stateIn(WhileSubscribed)`-обёртку (только `.value`, поток никто
 * не собирал) — она всегда отдавала `false`, переключатель в «Заботе» был мёртв.
 * Лечение: чтение настроек в момент действия — через [enabled], без кэша.
 */
object OwnerAsk {

    /** Текущее значение настройки; читает настройки заново при каждом вызове. */
    suspend fun enabled(settings: Flow<NotificationSettings>): Boolean =
        settings.first().completionOwnerAsk
}
