package app.duo.home.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * §13, сценарий 1: холодный старт до первого кадра (TimeToInitialRender).
 *
 * На чистом устройстве (как в CI) приложение открывает экран входа — меряем
 * именно путь запуска процесса до первого кадра, он одинаков для всех экранов.
 * CompilationMode.None(): baseline-профиля в проекте пока нет — без AOT
 * результат детерминирован и сравним «до/после» на одном устройстве.
 *
 * Числа эмулятора — шумный тренд (suppressErrors=EMULATOR), решение по
 * оптимизциям принимать только по замерам на реальном устройстве (§11).
 */
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun coldStartup() = benchmarkRule.measureRepeated(
        packageName = "app.duo.home",
        metrics = listOf(StartupTimingMetric()),
        compilationMode = CompilationMode.None(),
        iterations = 5,
        startupMode = StartupMode.COLD,
        setupBlock = { pressHome() },
    ) {
        startActivityAndWait()
    }
}
