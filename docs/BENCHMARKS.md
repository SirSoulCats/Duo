# Бенчмарки Duo (R9 / §13)

Замерять — **только цифрами**, сравнивать «до/после» на **одном и том же**
устройстве и в одном состоянии (§13). Решения по оптимизациям без цифр не
принимаются.

## 1. Macrobenchmark (CI и локально)

Модуль `benchmark/` (com.android.test) меряет **холодный старт** варианта
`:app:benchmark` (копия release: R8, debug-подпись, `<profileable>`).

```bash
# локально (эмулятор или устройство подключены):
./gradlew :benchmark:connectedBenchmarkAndroidTest
```

В CI тот же запуск идёт в job `Instrumented tests (emulator)`; числа попадают
в **job summary** (⚠️ эмулятор — шумный источник: `suppressErrors=EMULATOR`,
значения — трендовый сигнал, не истина в последней инстанции).

- Отчёты JSON/traces: `benchmark/build/outputs/connected_android_test_additional_output/`.
- Baseline-профиль (PR-8): генерится `./gradlew :app:generateBaselineProfile`
  (Gradle Managed Device `pixel6Api31`, нужен KVM) или вручную —
  `gh workflow run baseline-profile.yml --ref <ветка>`; результат коммитится в
  `app/src/main/generated/baselineProfiles/`. До первого прогона профиля замер
  идёт в `CompilationMode.None()` (детерминированно); когда профиль появится —
  добавим вариант `Partial` для сравнения. Ограничение сценария: старт до экрана
  входа (без логина Duo).

## 2. Ручные сценарии §13 (устройство из §11)

| Сценарий | Инструмент |
|---|---|
| 1. Холодный старт | `tools/bench_start.sh [пакет]` (`am start -W`, TotalTime) |
| 2. Скролл, janky frames | `tools/bench_scroll.sh [пакет]` (`dumpsys gfxinfo`) |
| 3. Рекомпозиция | Compose Recomposition Counts (debug-режим), экран «Сегодня» |
| 4. Память картинок | `adb shell dumpsys meminfo <пакет>` |
| 5. Камера/QR | время до готовности кадра `QrScannerScreen` |
| 6. Firestore в фоне | батарея + `NetworkStats` за 30 мин на «Сегодня» |
| 7. Фоновые задачи | `adb shell dumpsys jobscheduler` (NotificationPollWorker) |
| 8. Виджет | время `DuoWidget.refresh` на живом домашнем экране |

Пакет по умолчанию в скриптах — `app.duo.home.debug` (тестовая сборка §11).

## 3. Как сравнивать «до/после»

1. Замер «до» → фиксируете цифры (этот PR даёт первую базу в job summary).
2. Правка → замер «после» **тем же способом, на том же устройстве**.
3. Разница < шума эмулятора — не считается улучшением; для решения берите
   реальное устройство (§11).
