package app.duo.home.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Генератор Baseline Profile (релиз-хвост PR-8): сценарий — холодный старт Duo
 * до экрана входа (на чистой установке путь идёт через онбординг).
 *
 * Запуск: `./gradlew :app:generateBaselineProfile` — Gradle Managed Device
 * `pixel6Api31` (нужен KVM), либо `workflow_dispatch` у `.github/workflows/baseline-profile.yml`.
 * Результат коммитится в `app/src/main/generated/baselineProfiles/` (см. docs/BENCHMARKS.md).
 *
 * Ограничение v1: сценарии после авторизации (лента/финансы/задачи) в профиль
 * не входят — на свежем эмуляторе нет входа Duo; добавим, когда появится
 * benchmark-обход авторизации.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun startup() = rule.collect(
        packageName = "app.duo.home",
        includeInStartupProfile = true,
    ) {
        pressHome()
        startActivityAndWait()
    }
}
