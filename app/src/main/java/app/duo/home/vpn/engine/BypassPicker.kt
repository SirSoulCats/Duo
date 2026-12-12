package app.duo.home.vpn.engine

/** Результат прогона одной стратегии: [latencyMs] — отклик сервера, `null` — молчит/обрыв. */
data class ProbeResult(val strategy: BypassStrategy, val latencyMs: Long?)

/**
 * Выбор лучшей стратегии по замерам «🔧 Подобрать обход»: выигрывает самый быстрый отклик,
 * если никто не ответил — возвращаем `null` (оставляем текущую).
 */
object BypassPicker {
    fun pick(results: List<ProbeResult>): BypassStrategy? =
        results
            .filter { it.latencyMs != null }
            .minByOrNull { it.latencyMs ?: Long.MAX_VALUE }
            ?.strategy
}
