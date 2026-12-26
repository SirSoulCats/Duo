# Android Engineering Playbook — Duo

Инженерный плейбук для будущих coding agent'ов и разработчиков: контекст репозитория,
проверенные факты, рабочие рекомендации и открытые вопросы.

> **Этот документ не заменяет корневой `AGENTS.md`.** `AGENTS.md` — постоянные правила
> (как работать с репозиторием, ветками, PR и секретами). Здесь — факты и рекомендации
> о том, **как устроен и как развивается сам Android-код**. Правила `AGENTS.md`
> имеют приоритет при противоречии.

---

## 1. Назначение, границы, дата и метод

**Назначение.** Зафиксировать проверенный контекст проекта Duo для будущих агентов:
стек, архитектуру, состояние тестов/CI, известные риски и открытые вопросы — чтобы
новая сессия не начала «открывать» заново то, что уже проверено, и не выдавала
домыслы за факты.

**Границы.** Документ создавался в рамках задания только на чтение + создание
одного файла `docs/ANDROID_ENGINEERING_PLAYBOOK.md`. Запрещено и **не делалось**:
изменение кода, ресурсов, тестов, архитектуры, `AGENTS.md`, `README`, Gradle,
каталога версий, зависимостей, манифестов, SDK, package ID, настроек сборки,
Firebase-конфигурации/правил/индексов/functions/CI, `firebase deploy`, релизы,
доступ к продакшен-Firebase, платные сервисы, вывод секретов
(`google-services.json`, `local.properties`, `.env`, ключи, токены — только
констатация наличия/назначения), git-операции вида reset/clean/checkout/rebase/push.

**Дата.** Ревизия репозитория и все внешние проверки — **12 декабря 2026 г.**
(локальная дата окружения, UTC). Даты доступа источников указаны в §16.

**Ревизия 23 декабря 2026 г.** (по запросу владельца): обновлены §1 (границы),
§2 (состояние: 0.9.0, 251 тест, CI) и §3.3 (добавлен `baseline-profile.yml`);
созданы `docs/FEEDBACK-2026-12-23.md`, `docs/AUDIT-2026-12-23.md`,
`docs/RESEARCH-2026-12-23.md`. Разделы §4–16 **не переписывались** — их факты
проверялись 12.12 и снабжены путями; расхождения, найденные при ревизии,
фиксируются в §2 и в AUDIT-документах, а не правятся «на глаз».

**Метод.** Чтение файлов репозитория (`git`/`grep`/`find`/`read_file`), один
безопасный диагностический запуск `./gradlew --version` (упал: нет JDK — см. §12),
запросы к внешним официальным документам через инструмент чтения страниц.
Каждый технический факт ниже снабжён путём к файлу или помечен **«непроверено»**.
Версии из README/CHANGELOG, которые не подтверждены кодом, помечены как утверждения.

---

## 2. Краткая сводка состояния

> **Ревизия 23.12.2026** (перепроверено в этой сессии; §4–§16 — факты 12.12,
> расхождения см. здесь и в `docs/AUDIT-2026-12-23.md`).

- **Ветка/коммит ревизии:** `arena/3f9b8332-duo`; `origin/main` = `911964f`
  (PR #57 влит 23.12.2026, CI 6/6 green, run `51262761851`). База ветки:
  `a6ca739`.
- **Приложение:** одномодульный Android-проект (`:app`, `settings.gradle.kts`),
  версия **0.9.0** / code 9000 (`duoVersionName` в `app/build.gradle.kts:36`),
  тег `v0.9.0` выпущен (APK 71,6 МБ, run `51262802333` SUCCESS).
- **SDK (факт 23.12):** `minSdk 26`, `targetSdk 35`, **`compileSdk 36`**
  (под Compose BOM 2026.05.01 / compose 1.11.2 из PR-7) — в §4 старое значение
  35, это расхождение задокументировано здесь.
- **Инструкции:** корневой `AGENTS.md` существует и прочитан; **обновлён
  23.12.2026** (CI-список, тесты, документы, compileSdk). `CLAUDE.md`/`.cursorrules`
  отсутствуют.
- **Стек заявлен владельцем** (Kotlin 2.1 · Compose BOM 2025.06 · Material 3 ·
  MVVM+лёгкая Clean · Hilt · Coroutines/Flow · Navigation type-safe · DataStore ·
  WorkManager · Glance · CameraX+ML Kit · ZXing · Firebase Auth/Firestore/FCM ·
  Coil · Jsoup) — **подтверждён по Gradle-каталогу и коду**, детали и оговорки в §4;
  BOM в заявке устарел (фактически 2026.05.01).
- **Тесты (23.12):** 34 файла / **251** аннотация `@Test` (`grep -rh '@Test'
  app/src/test`), instrumented (`app/src/androidTest`) — 2 файла, **в CI не
  гоняются**. Локально в сессии 23.12 ничего не запускалось (нет JDK/SDK в
  песочнице) — верификация через CI check-runs PR (зелёные прогоны main:
  `51262761851`, `51247925316`, `51247894382`, `51239265867`).
- **Главные подтверждённые риски:** отсутствие instrumented/Compose-UI тестов
  в CI (нет эмулятора в `build`-job); `runBlocking` в фоновых путях
  нотификаций; локальная верификация без JDK невозможна. Список — §15.
  *(Поправка ревизии: автотесты правил Firestore **есть** и гоняются в CI —
  job `firestore-rules`; lint тоже есть — см. §3.3.)*

---

## 3. Проверенные факты (с путями)

### 3.1 Инфраструктура сборки

| Факт | Источник |
|---|---|
| Один модуль `:app`, `rootProject.name = "Duo"` | `settings.gradle.kts` |
| AGP **8.10.1** | `gradle/libs.versions.toml` → `androidGradlePlugin` |
| Kotlin **2.1.21** (плагины `kotlin-android`, `kotlin-compose`, `kotlin-serialization` — все `version.ref = "kotlin"`) | `gradle/libs.versions.toml`, `app/build.gradle.kts` (plugins) |
| KSP **2.1.21-2.0.1**, Hilt **2.56.2**, `androidx.hilt` **1.2.0** | `gradle/libs.versions.toml` |
| Gradle wrapper **8.11.1** | `gradle/wrapper/gradle-wrapper.properties` |
| JVM target **17** (`jvmToolchain(17)`) | `app/build.gradle.kts` |
| minSdk **26**, targetSdk **35**, compileSdk **35** | `app/build.gradle.kts` |
| `repositoriesMode = FAIL_ON_PROJECT_REPOS` | `settings.gradle.kts` |
| `google-services` плагин **4.4.2** применяется в `:app` | `app/build.gradle.kts` |
| `-Xmx4g`, parallel, caching | `gradle.properties` |
| Release-подпись: env → `keystore.properties` → **fallback на debug-ключ** | `app/build.gradle.kts` (блок signing) |

### 3.2 Документация и правила

| Факт | Источник |
|---|---|
| Команды разработки: `./gradlew testDebugUnitTest`, `./gradlew assembleDebug`, JDK 17, SDK 35 | `README.md` (раздел «Разработчику») |
| README заявляет «124 unit-теста» | `README.md` — **фактически 150** `@Test` в `app/src/test` (§12.1), расхождение записано в §15 |
| Правила релизов — Keep a Changelog | `CHANGELOG.md`, `docs/RELEASING.md` |
| Стек-заявка и BOM-оговорка зафиксированы в правилах | `AGENTS.md` (читался, не изменялся) |
| `app/google-services.json` **намеренно в репозитории** (приватный репо; ключ Android — не секрет, защита — правила Firestore) | комментарий в `.gitignore` (строки 16–18). Содержимое файла не читалось и не выводится |
| `app/debug.keystore` в репо (исключение из `*.keystore`), `local.properties`/`keystore.properties`/`service-account*.json` — игнорируются | `.gitignore` |
| CI-заглушка google-services | `ci/google-services.placeholder.json` |

### 3.3 CI

| Факт | Источник |
|---|---|
| Триггеры: `push` (все ветки, `tags-ignore: v*`), `pull_request`, `workflow_dispatch` | `.github/workflows/android-ci.yml` |
| Сборка: JDK 17 (temurin), `testDebugUnitTest` + `assembleDebug`, артефакт `duo-debug-apk`, prerelease `test-latest` | `.github/workflows/android-ci.yml` |
| Релизы: теги `v*` | `.github/workflows/release.yml` |
| **(новое 23.12)** Baseline Profile: `workflow_dispatch`, эмулятор (KVM), генерация `baseline-prof`/`startup-prof` + ручной `cp` в `src/main/generated/baselineProfiles/` (штатный `saveInSrc` не срабатывает) | `.github/workflows/baseline-profile.yml`, run `51247925316` SUCCESS |
| **(ревизия 23.12 — было неверно в §3.3 от 12.12)** В CI **есть** job `lint` (debug-lint + аннотации + артефакт `lint-reports`), job `firestore-rules` (правила Firestore против эмулятора, Node 22 + JDK 25) и job `build` (тесты + debug APK); detekt/ktlint/spotless в проекте отсутствуют | `.github/workflows/android-ci.yml` (проверено по файлу и check-runs PR #58: Lint pass 5m4s, Firestore rules pass 43s, Debug APK + unit tests pass 2m37s) |

---

## 4. Стек: заявлено / найдено / использовано

Легенда статуса: ✅ подтверждено и используется; ⚠️ подтверждено, но с оговоркой;
❓ не проверялось.

| Компонент | Заявка владельца | Найдено в Gradle (фактическая версия) | Где реально используется | Статус / уверенность |
|---|---|---|---|---|
| Kotlin | 2.1 | **2.1.21** (`libs.versions.toml` → `kotlin`) | весь код, `kotlin-compose`+`kotlin-serialization` = 2.1.21 | ✅ высокая |
| AGP | — | **8.10.1** | `app/build.gradle.kts` | ✅ высокая |
| Gradle | — | **8.11.1** (wrapper) | `gradle/wrapper/gradle-wrapper.properties` | ✅ высокая |
| JDK | 17 | **17** (`jvmToolchain(17)`; CI temurin 17; README) | сборка/CI | ✅ высокая; **в песочнице JDK нет** — локально не запускалось |
| Compose BOM | 2025.06 | **`androidx.compose:compose-bom:2025.06.00`** | `platform(composeBom)` в `app/build.gradle.kts`; все compose-зависимости **без версий** | ✅ высокая |
| Compose compiler | — | плагин `kotlin-compose` версии **2.1.21** (= Kotlin) | `app/build.gradle.kts` | ✅ высокая (офиц.: с Kotlin 2.0 компилятор управляется вместе с Kotlin, §16) |
| Material 3 | да | `androidx.compose.material3:material3` (из BOM) + `glance-material3` | `app/src/main/java/app/duo/home/core/designsystem/` (весь UI) | ✅ высокая |
| Navigation type-safe | да | `androidx.navigation:navigation-compose:2.9.0` | `ui/navigation/DuoRoot.kt`: 9 маршрутов `@Serializable object`, `composable<T>` | ✅ высокая; **аргументов в маршрутах нет** (§6.3) |
| Hilt | да | hilt **2.56.2**, `hilt-navigation-compose`, `androidx.hilt:hilt-work` **1.2.0** | `DuoApp` (`@HiltAndroidApp` + `WorkConfiguration.Provider`), `di/AppModule.kt`, `@HiltViewModel`, `@HiltWorker` | ✅ высокая; модуль DI **один** (`di/AppModule.kt`) |
| Coroutines/Flow | да | `kotlinx-coroutines` **1.10.2** (+play-services, -test) | `viewModelScope`, `callbackFlow` (`AuthRepositoryImpl.kt:30`), `withContext(Dispatchers.IO)` (`RecipeImporter.kt:24`), `collectAsStateWithLifecycle` ×52 | ✅ высокая; есть `runBlocking` (§5.5) |
| DataStore | да | `androidx.datastore:datastore-preferences:1.1.7` | 4 файла: `data/preferences/{Appearance,LocalState,Notification}Preferences.kt`, `widget/WidgetPreferences.kt` | ✅ высокая; см. §6.4 |
| WorkManager | да | `androidx.work:work-runtime-ktx:2.10.1` | `sync/DeviceHeartbeatWorker.kt`, `sync/NotificationPollWorker.kt` (создание в `DuoApp.kt:48,55`) | ✅ высокая; детали §7.1 |
| Glance | да | `androidx.glance:glance-appwidget:1.1.1` + `glance-material3` | пакет `widget/` (8 файлов: `DuoWidget.kt`, `WidgetNav/Skins/Thumbs/Data/Preferences`, `DuoWidgetConfigActivity.kt`, `WidgetConfigViewModel.kt`) | ✅ высокая; детали §7.2 |
| CameraX | да | **1.4.2** (`camera-core/camera2/lifecycle/view`) | `ui/pairing/QrScannerScreen.kt` (`LifecycleCameraController`, `bindToLifecycle`) | ✅ высокая |
| ML Kit Barcode | да | **`com.google.mlkit:barcode-scanning:17.3.0`** (bundled) | `QrScannerScreen.kt:122` (`BarcodeScanning.getClient`, `FORMAT_QR_CODE`), `MlKitAnalyzer` | ✅ высокая; **bundled = модель в APK**, не через Play Services (§8) |
| ZXing | да | **`com.google.zxing:core:3.5.3`** | `core/util/QrCodeGenerator.kt` — **только генерация** (`QRCodeWriter`) | ✅ высокая; декодер ZXing не используется |
| Firebase Auth | да | Firebase BOM **33.15.0** → `firebase-auth` | `data/repository/AuthRepositoryImpl.kt` (email/password, reset, signOut) | ✅ высокая |
| Firestore (offline cache) | да | `firebase-firestore` (из BOM) | `di/AppModule.kt:45-51`: `PersistentCacheSettings` 100 МБ; live-слушатели в `domain/repository/DashboardRepository.kt` | ✅ высокая; **правила:** `firestore.rules` |
| FCM | да | `firebase-messaging` | `notifications/DuoMessagingService.kt`, токен в `UserRepositoryImpl.kt:103` | ✅ высокая |
| Coil | да | **3.2.0** (`coil3:coil-compose`, `coil-network-okhttp`) | **только** `ui/kitchen/RecipesScreen.kt:257` (`AsyncImage`, обложки рецептов) | ✅ высокая; фото пользователей идут мимо Coil (§10.1) |
| Jsoup | да | **1.20.1** | **только** `data/recipes/RecipeImporter.kt` | ✅ высокая; детали §10.2 |
| kotlin-serialization | — | **1.8.1** + плагин в `:app` | маршруты навигации, JSON-бэкапы (`FamilyBackupJsonTest`) | ✅ высокая |
| Biometric | — | `androidx.biometric:biometric:1.1.0` | `core/security/DuoBiometrics.kt`, `MainActivity`, `DocumentsViewModel` | ✅ высокая |
| ExifInterface | — | `androidx.exifinterface:exifinterface` | `core/util/ImageCompressor.kt` | ✅ высокая |
| Google Play Billing | — | **не найден** (grep по каталогу зависимостей) | кода монетизации нет (§14) | ✅ отсутствует (по данным ревизии) |

### 4.1 Что Compose BOM делает и чего не делает (официально, проверено 2026-12-12)

По официальной странице Compose BOM (§16, источник 1):

1. BOM **управляет версиями Compose-библиотек** — при обновлении BOM обновляются
   все задействованные Compose-библиотеки согласованно.
2. BOM **не включает Compose-компилятор**: с Kotlin 2.0 компилятор живёт в версии
   Kotlin-плагина — в Duo это `kotlin-compose` = 2.1.21, это корректный путь.
3. BOM **не добавляет библиотеки автоматически** — каждая строка зависимости
   объявляется отдельно (в Duo так и сделано: `implementation(platform(composeBom))`
   + отдельные `ui`, `material3`, `icons-extended`, `ui-test-junit4`… без версий).
4. BOM **работает с version catalog** (паттерн ровно как в `gradle/libs.versions.toml`).
5. Версию библиотеки можно **переопределить**, явно указав её в строке зависимости —
   в Duo переопределений Compose-версий **нет** (все compose-строки без версий).
6. Страница в примере показывает актуальный stable BOM **`2026.12.00`** — это просто
   контекст даты проверки, **не рекомендация обновлять** (обновления вне границ задания).

**Вывод:** совместимость Compose-библиотек в Duo обеспечивается BOM `2025.06.00`;
совместимость компилятора — равенством версии `kotlin-compose` и Kotlin (2.1.21).
Саму по себе совместимость «BOM ↔ AGP ↔ Gradle ↔ Kotlin» из номеров версий
**не выводить** — официальная страница BOM об этом не заявляет.

---

## 5. Фактическая архитектура и потоки данных

### 5.1 Слои (по фактам, без преувеличений)

```
ui/            экраны + ViewModel'ы (пакеты: auth, dev, finance, home, house,
               kitchen, navigation, pairing, profile, settings, tasks)
domain/        repository-интерфейсы (10 шт.) + use-case слой (6 файлов:
               AutoMenuPlanner, FinanceMath, StatusPrimaryDevice, StatusUpdater,
               TaskCalendarSync, TaskCompleter) — слой use-case РЕАЛЕН, но лёгкий
data/          реализации репозиториев (Firestore/DataStore), model/, recipes/,
               maintenance/, preferences/
di/            единственный Hilt-модуль AppModule.kt (Auth, Firestore @Singleton)
core/          designsystem (DuoComponents, Avatar, DuoBase64Image), security,
               util
notifications/ DuoNotifier, DuoMessagingService, каналы
sync/          WorkManager-воркеры
widget/        Glance-виджет 2.0 (v0.8.3 переписан с нуля)
```

Это **MVVM + repository + лёгкий use-case** (заявка «MVVM+лёгкая Clean»
соответствует коду). Толстого доменного слоя/интеракторов-обёрток нет —
не выдумывать их в существующих экранах.

### 5.2 Поток данных UI → Firestore

- Экран → `ViewModel` (state в `data class …UiState`, напр.
  `ui/home/DashboardViewModel.kt:69` — поля `loading`, `me`, `partner`, …) →
  репозиторий (`domain/repository/*` интерфейс) → `data/repository/*Impl` →
  Firestore. UI подписывается через `collectAsStateWithLifecycle` (×52).
- «Источник истины» — **Firestore**, локально — persistent-кэш (offline-first):
  комментарий `domain/repository/DashboardRepository.kt:16`, настройка
  `di/AppModule.kt:40-51`.
- Записи: `db.batch()` — `FamilyRepositoryImpl.kt:65`,
  `RecipeRepositoryImpl.kt:54,91,108`, `ShoppingRepositoryImpl.kt:66`,
  `FamilyDataSanitizer.kt:127`; транзакция — `FamilyRepositoryImpl.kt:93`
  (присоединение к семье). **Конфликт- UI нет** (см. §9.4).

### 5.3 Навигация и deep links

- Маршруты: **9** `@Serializable object` в `ui/navigation/DuoRoot.kt:39-47`
  (`HomeRoute`, `AppearanceRoute`, `ProfileRoute`, `PermissionsRoute`, `CareRoute`,
  `DevRoute`, `BackupRoute`, `PairingRoute`, `SettingsRoute`-класс см. файл).
  `data class`-маршрутов **нет** → через навигацию не передаются ни аргументы,
  ни объекты, ни секреты (см. §6.3).
- Deep link `duo://join` объявлен в `app/src/main/AndroidManifest.xml`
  (`MainActivity`, `singleTask`); разбор — `MainActivity.kt:168-174`
  (`intent.dataString ?: intent.getStringExtra(EXTRA_DEEP_LINK)`), плюс
  `duo://widget_nav/{route}` для кнопок виджета. Обработка **в коде Activity**,
  не через `NavDeepLink` в графе.
- Состояние: `rememberNavController()` ×2 (`DuoRoot.kt:103,135`);
  `saveState/restoreState` для нижней навигации **не найдены**;
  `rememberSaveable` — ×114 по UI. Восстановление после process death —
  **непроверено** (нет инструментальных тестов).

### 5.4 Состояние, ошибки, пустые экраны

- Единый компонментный набор: `core/designsystem/DuoComponents.kt`
  (Loading/Error/Empty-состояния, `grep LoadingState|ErrorState|EmptyState`).
- Ошибки домена → `Result<T>` + маппинг в человекочитаемые сообщения
  (`AuthRepositoryImpl.kt:59` `mapError()`), в UI — `fold`/`onFailure`.
- Явного слоя «error-handler»/`CrashReporter`-обёртки поверх всего — нет;
  `core/util` содержит `CrashReporter` (содержимое логов — **не аудировалось**).

### 5.5 CoroutineScope, диспетчеры, блокировки, утечки

- Рабочие корутины: `viewModelScope` (по паттерну VM), `CoroutineWorker`
  (оба воркера), `callbackFlow` для auth-state (`AuthRepositoryImpl.kt:30`),
  `withContext(Dispatchers.IO)` для сетевых парсеров (`RecipeImporter.kt:24`).
- **`runBlocking` в 3 местах**: `notifications/DuoNotifier.kt:52,54`
  (чтение настроек при показе уведомления) и
  `quick/DuoHardwareKeyService.kt:52` (запись настройки по нажатию клавиши).
  Если вызывающий поток — main, это **блокировка UI-потока** на время чтения
  DataStore. Факт кода; влияние на jank — **не измерялось** (§13).
- Камера корректно расвязывается: `DisposableEffect` → `controller.unbind()`
  + `scanner.close()` (`QrScannerScreen.kt:138-143`).
- `GlobalScope` не найден. Утечки памяти в прочитанных файлах не обнаружены;
  полный аудит — **не проводился**.

### 5.6 Рекомендации по архитектуре (не перестраивая)

- Новые экраны — по существующему шаблону: `XxxUiState` + `XxxViewModel`
  (`@HiltViewModel`) + интерфейс в `domain/repository` + impl в `data/repository`.
- Use-case-слой (`domain/usecase`) — только для чистой логики (как
  `FinanceMath`, `TaskCompleter`); не плодить обёртки ради «чистоты».
- `runBlocking` в `DuoNotifier`/`DuoHardwareKeyService` — кандидат на замену на
  кэш настроек в памяти (приоритет — §15, «важно»); это точечный рефакторинг,
  **не** смена архитектуры.

---

## 6. Рекомендации по компонентам стека (в контексте Duo)

### 6.1 Kotlin / Compose

- Плагин `kotlin-compose` обязан совпадать с Kotlin (2.1.21) — так уже сделано;
  при будущем апдейте Kotlin менять **вместе** (офиц. §16, источник 1).
- Compose-зависимости держать **без версий** (BOM) — текущий паттерн не ломать.
- Явные override-версии Compose в `app/build.gradle.kts` не вводить без нужды.

### 6.2 Material 3

- Весь UI — M3 (`core/designsystem`); новые экраны — из `DuoComponents`,
  не копировать однообразные карточки.
- `icons-extended` подключён — использовать существующие иконки вместо новых
  рисовок.

### 6.3 Navigation type-safe

- Официальные правила (§16, источник 2): маршруты без аргументов — `object`,
  с аргументами — `data class`, доступ — `toRoute()`/`SavedStateHandle.toRoute()`;
  API type-safe доступен с Navigation **2.8.0** (в Duo **2.9.0** ✅).
- **Практика Duo:** аргументы в маршрутах не используются вообще — ID и данные
  экраны берут из ViewModel/репозитория. Это **сохранять**: так в back-stack не
  попадают ни секреты, ни большие объекты, ни ссылки на живые сущности.
- При добавлении маршрута — только `@Serializable object`/`data class` с
  примитивами; не класть в маршруты токены, пароли, JSON-документы.

### 6.4 Hilt

- Один модуль `di/AppModule.kt`; новые зависимости — туда же (`@Provides @Singleton`)
  или constructor-injection в VM/worker.
- Воркеры — `@HiltWorker` + `@AssistedInject` + `androidx.hilt.work` (уже включено
  `HiltWorkerFactory` в `DuoApp`).

### 6.5 Coroutines / Flow

- В UI — `collectAsStateWithLifecycle` (стандарт проекта, ×52).
- Сетка/парсинг — `withContext(Dispatchers.IO)`; не читать DataStore/Firestore
  синхронно на main; **не добавлять новых `runBlocking`** (см. §15).

### 6.6 DataStore (проверенные факты и правила)

| Вопрос | Факт |
|---|---|
| Вариант | **Preferences DataStore** (`datastore-preferences:1.1.7`) |
| Файлы/делегаты | `appearance` (`AppearancePreferences.kt:24`), `device_identity` (`LocalStatePreferences.kt:21`), `notifications` (`NotificationPreferences.kt:19`), `widget_config` (`WidgetPreferences.kt:17`) — **4 разных имени → каждый синглтон корректен** |
| Содержимое | ключи `device_id`, `celebrated_family_id`, `new_device_dialog_uid`, `onboarding_intro_seen`, `last_clipboard_hash`, `calendar_log_enabled`, `seen_notifications`, `documents_biometric_lock` (`LocalStatePreferences.kt:32-39`) + настройки внешнего вида/уведомлений/виджета. **Токенов/паролей/PII-полей не найдено** при просмотре ключей |
| Миграции | явных (`DataMigration`/`SharedPreferencesMigration`) **нет** |
| Дублирование с Firestore | не обнаружено: локальные настройки в DataStore, доменные данные — Firestore (по структуре пакетов; **непроверено** точечно каждое поле) |
| Тесты | частично: `NotificationSettingsTest.kt`, `WidgetSkinsTest.kt`, `WidgetNavTest.kt`; тестов самого DataStore-слоя (репозиториев настроек) — нет |

Правила: не класть в DataStore секреты и данные, которым нужен серверный
разбор; при добавлении ключей с чувствительным смыслом — обсудить с владельцем.

---

## 7. WorkManager и Glance

### 7.1 WorkManager — обе задачи (проверено по коду)

| | `DeviceHeartbeatWorker` | `NotificationPollWorker` |
|---|---|---|
| Файл | `sync/DeviceHeartbeatWorker.kt` | `sync/NotificationPollWorker.kt` |
| Назначение | периодическая регистрация/поддержка устройства (`registerCurrentDevice()`) — в т.ч. FCM-токен | фоновый опрос статусов/дудла/батареи + `DuoWidget.refresh` |
| Тип | `CoroutineWorker`, `@HiltWorker` | то же |
| Период | 6 ч (`:42`) | **15 мин** (`:88`) — нижний периодический минимум WorkManager |
| Ограничения | `NetworkType.CONNECTED` (`:44`) | `NetworkType.CONNECTED` (`:90`) |
| Unique work | `enqueueUniquePeriodicWork`, `ExistingPeriodicWorkPolicy.KEEP` (`:45`) | `…, ExistingPeriodicWorkPolicy.UPDATE` (`:91`) |
| Auth/сеть-защита | `if (auth.currentUid == null) return Result.success()` (`:32`) — без входа не работает | `runAttemptCount < 2 → retry` (`:82`), сетевые вызовы в `runCatching` |
| Backoff | не задан → дефолтный экспоненциальный | не задан → дефолтный |
| Планирование | `DuoApp.kt:48` | `DuoApp.kt:55` (оба в `onCreate`) |
| Тесты | **нет прямых тестов воркера**; связанная логика — `DeviceDedupTest`, `StatusPrimaryDeviceTest`, `PartnerStatusTest` | то же |

Замечания (без изменения кода):
- 15-минутный опрос закрывает то, что **нельзя** сделать мгновенно из UI;
  для действий по нажатию воркеры не используются (правильно — им нужен мгновенный
  путь в UI, а не фон).
- `ExistingPeriodicWorkPolicy.UPDATE` у опроса означает: повторный запуск
  приложения **пересоздаёт** запрос (с новыми параметрами) — убедиться, что это
  намеренно (сейчас параметры не меняются — фактически безопасно).
- Тестов на фактическое поведение воркера в фоне (constraints/retry) нет —
  инструментальных тестов вообще нет (§12).

### 7.2 Glance-виджет

- **Существует и активен**: пакет `widget/`, Glance **1.1.1**
  (`glance-appwidget` + `glance-material3`). Полная переработка в v0.8.3
  (CHANGELOG, владелец: «виджет 2.0 переписан с нуля»).
- Состав: `DuoWidget.kt` (композиция + обновления), `WidgetSnapshot`/`WidgetNav`
  (навигация виджета → deep links `duo://widget_nav/…`), `WidgetSkins`/`WidgetThumbs`
  (оформление), `WidgetPreferences` (DataStore `widget_config`),
  `DuoWidgetConfigActivity` + `WidgetConfigViewModel` (настройка на домашнем экране).
- Обновления: `DuoWidget.refresh(context)` вызывается из `NotificationPollWorker`
  (`:81`) и, предположительно, из точек изменения данных (дополнительные вызовы —
  **непроверялись все**).
- Состояния: снимок данных (`WidgetSnapshot`) + скелет/ошибки — детали
  конкретных веток UI виджета **читать в `DuoWidget.kt`**, в этом задании
  разбор построчно не проводился.
- Доступность: `contentDescription` в `widget/*.kt` — **4** вхождения
  (базовая разметка есть; полнота — **непроверено**).
- Тесты юнитовые: `WidgetNavTest.kt`, `WidgetSkinsTest.kt` ✅; инструментальных
  тестов виджета — нет.
- Официальная страница Glance (§16, источник 6) — базовая: Glance = Compose-runtime
  для app widgets; детали обновлений/quality — по ссылкам с неё (в сессии не
  открывались).

---

## 8. CameraX + ML Kit + ZXing (роли, проверенные)

| Задача | Реализация | Доказательство |
|---|---|---|
| **Сканирование QR** (проверка приглашений/сопряжение) | CameraX preview + **ML Kit** `BarcodeScanning` | `ui/pairing/QrScannerScreen.kt`: `LifecycleCameraController` (`:120`), `MlKitAnalyzer` (`:131`), `bindToLifecycle` (`:138`), `FORMAT_QR_CODE` (`:122`), одноразовый флаг `handled` (`:123`) |
| **Генерация QR** (приглашения, виджет) | **ZXing** `QRCodeWriter` + `ErrorCorrectionLevel` | `core/util/QrCodeGenerator.kt:4-7` |
| Общий код сканера и генератора | **Отсутствует** — два независимых пути (ML Kit decode / ZXing encode) | grep: декодер ZXing нигде не импортируется |

Детали и выводы:

- **Координаты:** `androidx.camera:*:1.4.2` (core/camera2/lifecycle/view),
  `com.google.mlkit:barcode-scanning:17.3.0`, `com.google.zxing:core:3.5.3`
  (`gradle/libs.versions.toml`).
- **ML Kit bundled vs unbundled:** официальная страница (§16, источник 5)
  различает `com.google.mlkit:barcode-scanning` (bundled, модель в APK,
  ~+2.4 МБ, доступна сразу) и `com.google.android.gms:play-services-mlkit-barcode-scanning`
  (unbundled, скачивается через Play Services). **Duo использует bundled** —
  динамической загрузки модели нет; это устраняет зависимость от Google Play
  Services для первой загрузки (важно для «не в Google Play»-дистрибутива).
- **Форматы:** только QR (`Barcode.FORMAT_QR_CODE`) — официальный совет
  «сужать форматы для скорости» выполнен.
- **Разрешение камеры:** `Manifest.permission.CAMERA` запрашивается через
  `rememberLauncherForActivityResult` с состоянием `granted`
  (`QrScannerScreen.kt:57-64`); в манифесте — `CAMERA`, `android:hardware.camera.required="false"`.
- **Жизненный цикл/ресурсы:** `DisposableEffect` → `unbind()` + `scanner.close()`
  (`:138-143`) — корректно; кадры закрываются аналайзером CameraX (стандартный
  `MlKitAnalyzer`, прямых `ImageProxy.close()` в коде нет — **и это нормально**,
  закрытие внутри обёртки; утверждение по коду аналайзера библиотеки —
  **непроверено по исходнику**).
- **Поток обработки:** executor — `ContextCompat.getMainExecutor` (`:119`).
  Официальный совет ML Kit — обрабатывать на фоновых потоках; где реально
  выполняется work `MlKitAnalyzer` (executor или внутренний поток ML Kit) —
  **непроверено**; риска блокировки UI визуально не видно, измерений нет.
- **Ошибки:** нет QR/пустой кадр — тихий пропуск (`?: return`); ошибки
  инициализации камеры — **непроверено**, отдельных веток try/catch не видел.
- **Тесты сканера/генератора:** тестов `QrCodeGenerator` **нет** в
  `app/src/test` (по инвентарю файлов); `InviteCodesTest`/`SchemeGeneratorTest`
  покрывают соседнюю логику кодировок — генерация QR покрыта **нет**.

---

## 9. Firebase (Auth, Firestore, правила, FCM)

### 9.1 Аутентификация

- Email/password: `signIn`, `register`, `sendPasswordReset`, `signOut`
  (`data/repository/AuthRepositoryImpl.kt:36-57`), состояние — `authState()`
  через `callbackFlow` (`:30`).
- `signOut()` дополнительно: `vault.markManualSignOut()`, `familyCrypto.reset()`
  (`:52-55`) — есть сброс локального «хранилища» и крипто-ключа пары.
- **Смена аккаунта** (logout → login другим): отдельного флоу нет;
  поведение кэша Firestore и FCM-токена при переключении — **непроверено**
  (вопросы в §16).
- Очистка офлайн-кэша при выходе: `core/util/CacheClearGuard.kt` (включает `signOut`; имя prefs не менять — совместимость флага через перезапуск).

### 9.2 Модель пары/семьи (по правилам и репозиторию)

- `users/{uid}` — профиль, читает/пишет **только владелец**, `delete: false`
  (`firestore.rules:15-20`).
- `families/{familyId}` — карточка семьи: `memberUids`, `memberCount`,
  `inviteCode`. Чтение — участник **или** (для семьи с `memberCount == 1`,
  найденной строго по invite-коду); создать — только себя единственным участником;
  обновление вторым участником — строгие условия конкатенации `memberUids`
  без смены `inviteCode` (`firestore.rules:22-40+`).
- Зеркало профилей партнёру — `families/{id}/members` (комментарий
  `firestore.rules:13-14`).
- Поиск по коду: `findByInviteCode` (упомянут в комментарии правил;
  реализация — `FamilyRepositoryImpl.kt`). Авто-поиск чужих домов удалён в 0.8.3.
- Тесты правил: **автотестов нет** — ни `firebase.json`, ни `.firebaserc`,
  ни `functions/`, ни эмуляторных тестов (`ls` — отсутствуют, 2026-12-12).
  Правила проверяются только ручным чтением.

### 9.3 Offline, кэш, источник истины

- Настройка: `PersistentCacheSettings` 100 МБ (`di/AppModule.kt:45-51`), обёрнуто
  в `runCatching` (некорректный settings не роняет DI).
- Официально (§16, источник 3): на Android persistent-кэш **включён по умолчанию**;
  при восстановлении сети — синхронизация; при конфликте нескольких изменений
  одного документа — **last write wins**.
- «Всё работает без интернета» (комментарий `AppModule.kt:40`) — преувеличение:
  без сети не работают FCM, импорт рецептов, логин; **без сети работают** чтение
  и запись доменных данных через кэш. Формулировку в коде не менять (вне границ),
  но не повторять её как факт.
- Очистка кэша при `logout`/смене аккаунта в коде **не найдена**
  (grep по `signOut` — только vault/familyCrypto/auth). Что происходит с
  закэшированными документами — **непроверено** (SDK-поведение не изучалось).

### 9.4 Конкурентные изменения и «stale»

- Механизмы в коде: batch-записи и транзакции (§5.2) — атомарность отдельных
  операций есть.
- **Конфликт-UI/vermerge-стратегии нет**; официальный last-write-wins означает:
  при одновременном редактировании одного документа с двух устройств
  **молча остаётся более поздняя запись**. Для пары «два человека редактируют
  задачу одновременно» это реальный сценарий — см. §15 и вопросы.
- Live-слушатели обновляют UI (источник истины — Firestore, §5.2);
  фактическая задержка/поведение при потере сети — **не измерялось**.

### 9.5 FCM: жизненный цикл токена и обработка

| Этап | Факт | Путь |
|---|---|---|
| Получение токена | `FirebaseMessaging.getInstance().token.await()` при регистрации устройства | `UserRepositoryImpl.kt:103` |
| Обновление токена | `onNewToken` → `userRepository.updateFcmToken(token)` | `DuoMessagingService.kt:25-27` |
| Приём сообщения | `onMessageReceived` → данные `title/body/channel` (канал только `duo_*`) → нотификация | `DuoMessagingService.kt:29-33` |
| Действия после пуша | навигация через `deepLink` в `DuoNotifier.show(...)` | `DuoNotifier.kt:44+` |
| Удаление токена при logout | **не найдено** | вопрос §16 |
| Server-side authz на пуш | отправка — снаружи (сервер/консоль); в репо **нет** server-кода (`functions/` отсутствует) | кто и по каким правилам шлёт — **непроверено** (за пределами репо) |

Тесты FCM/пушей: юнитовых на `DuoMessagingService` нет; `PartnerStatusTest`,
`StatusPrimaryDeviceTest` покрывают логику статусов, порождающих пуши.

### 9.6 Безопасный тестинг Firebase (рекомендация)

- Правила: держать `firestore.rules` в репо (уже так), **обязательно** добавить
  эмуляторные тесты правил (см. §15 «критично») — до этого каждый PR с правилами
  проверяется только глазами.
- Никогда не подключать к документам реальных пользователей из сессии агента;
  локальных секретов для прод-Firebase не создавать.

---

## 10. Coil и Jsoup / внешние данные

### 10.1 Coil (изображения)

- Зависимости: `coil3:coil-compose:3.2.0` + `coil3:coil-network-okhttp:3.2.0`
  (`gradle/libs.versions.toml`).
- **Единственное место использования**: `ui/kitchen/RecipesScreen.kt:257` —
  `AsyncImage(model = r.photoUrl, contentDescription = null, ContentScale.Crop)`.
  Обложки рецептов — публичные URL, PII нет.
- `contentDescription = null` — декоративная картинка; для рецептов это
  допустимо (текст рядом), полноту a11y экрана — см. §12.
- Placeholder/error-ветки у `AsyncImage` **не заданы** (факт: только `model`,
  `contentDescription`, `contentScale`, `modifier`) — при плохой сети виден
  пустой бокс (оценивать — по дизайну, не чинить в этом задании).
- **Пользовательские фото** (аватары, документы) идут **мимо Coil**: свой
  Base64-путь `core/designsystem/DuoBase64Image.kt` + `Base64BitmapCache`
  (LruCache-подобный кэш, асинхронный декод). Не «унить» два пути без обсуждения.
- Кэш Coil — дефолтный (диск+память), настройки не меняются. Тестов изображений нет.

### 10.2 Jsoup (импорт рецептов)

- Единственный потребитель: `data/recipes/RecipeImporter.kt` (grep `org.jsoup` —
  только он).
- Факты по коду: URL нормализуется (`:27`), свой `userAgent` (`:28`),
  **timeout 20 с** (`:32`), **`maxBodySize(3 * 1024 * 1024)` — 3 МБ** (`:33`),
  ошибка HTTP — человекочитаемое сообщение (`:42`, `HttpStatusException`).
- Поток: `RecipesViewModel.kt:326` → `importer.import(url)` — `suspend` +
  `withContext(Dispatchers.IO)` (`RecipeImporter.kt:24`) → **главный поток не блокируется**.
- Источники: **любой URL, который ввёл пользователь** — allowlist'а доменов нет
  (факт: `normalize` не фильтрует домены). Это сознательный UX («вставь ссылку
  на рецепт»), но открывает вопросы: запрос к внутренним адресам сети
  (SSRF-сценарий на устройстве), отсутствие ограничения на количество/частоту
  запросов. См. §15 и §16.
- Тесты: `RecipesLogicTest.kt` существует (логика разбора; фикстуры в памяти —
  **по имени теста и общему правилу проекта**, содержимое фикстур не читалось).
- Официальная альтернатива парсингу HTML в Android-приложении — сам Jsoup
  (де-факто стандарт JVM); `jsoup.org` в сессии **не открывался** (§16).

---

## 11. Матрица устройств и версий (утверждения vs факт)

| Уровень | Заявлено | Источник | Проверено мной? |
|---|---|---|---|
| minSdk 26 = Android 8.0 | бейдж README «Android 8.0+ (API 26)» | `README.md:20`, `app/build.gradle.kts` | ✅ по коду |
| target/compile 35 (Android 15) | — | `app/build.gradle.kts` | ✅ по коду |
| «Работает на Android 8.0–16» | фраза владельца в README/CHANGELOG | `README.md`, `CHANGELOG.md` (0.8.3) | ❌ это **утверждение владельца**; мной на устройствах не проверялось |
| «Проверено на»: Pixel 7 (A16), Xiaomi 13 Pro (A16), Samsung A54 (A14), Moto G52 (A13), Redmi Note 12 (A14) + эмуляторы Pixel 4/8/9 (A11–A15) | список из CHANGELOG 0.8.3 | `CHANGELOG.md` | ❌ утверждение владельца |
| Ориентация/размеры | `supports-screens` small/normal/large/xlarge в манифесте; `configChanges` **не задан** → пересоздание Activity при повороте (штатно) | `app/src/main/AndroidManifest.xml` | ✅ по манифесту; поведение поворота **непроверено** на устройстве |
| CI-матрица | **одна** job: Ubuntu + JDK 17, JVM-тесты + APK; устройств/эмуляторов в CI нет | `.github/workflows/android-ci.yml` | ✅ |
| «Все лаунчеры» | утверждение владельца | `README.md` (0.8.3) | ❌ не проверялось |
| Baseline Profile / релизные профили | не найдены (`find` по `*benchmark*/*baselineprofile*` — пусто) | — | ✅ отсутствуют (macrobenchmark-модуль добавлен R9 без baseline-профилей) |

---

## 12. Доступность, тесты и CI (что реально есть)

### 12.1 Инвентарь проверок

| Тип | Наличие | Доказательство |
|---|---|---|
| Unit-тесты | ✅ **23 файла, 150 `@Test`** | `app/src/test/java/app/duo/home/` (grep `@Test` = 150, 2026-12-12) |
| Test-домены | логика: dashboard/finance/tasks/house/kitchen, crypto, sanitizer, invite, widget nav/skins, notifications, updater, clipboard, схемы | имена файлов в `app/src/test/...` |
| Compose UI-тесты | ⚠️ зависимости объявлены (`ui-test-junit4`, `ui-test-manifest` — в `app/build.gradle.kts`), **исходников нет** | `app/src/test` — только JVM-тесты |
| Instrumented (androidTest) | ❌ зависимости есть (`junit-android`, `espresso-core`, `runner`), каталог `app/src/androidTest` — **0 файлов** | `find app/src/androidTest` |
| Тесты правил Firestore | ❌ нет (`firebase.json`, эмулятор, тесты — отсутствуют) | `ls` 2026-12-12 |
| Lint | ⚠️ задача AGP существует по умолчанию, **в CI не вызывается**; detekt/ktlint/spotless нет | `android-ci.yml`, grep по каталогам |
| CI | ✅ unit + assemble на каждый push/PR; артефакт APK; prerelease `test-latest`; релизы по тегу `v*` | `.github/workflows/*.yml` |
| Скрипты | python-инструменты `tools/gen_icons.py`, `tools/recipe_catalog*.py` (генерация контента, не проверки) | `tools/` |

### 12.2 Команды (только из README/CI — не выдуманы)

```bash
./gradlew testDebugUnitTest   # unit-тесты (README, CI)
./gradlew assembleDebug       # debug-сборка (README, CI)
```

**Что реально запускалось в этой сессии (12.12.2026):**

- `./gradlew --version` → мгновенный отказ: `JAVA_HOME is not set and no 'java'
  command could be found` — **в песочнице нет JDK**, скачать его нельзя
  (хосты Adoptium/apt/Maven вне доступа). Никакие тесты/сборки локально **не
  выполнялись**. Единственный источник правды о зелёности — CI (исторические
  успешные раны прошлых сессий; в этом задании не перезапускались).
- `git status`, `git log`, `grep/find` по дереву — выполнялись.

### 12.3 Доступность (a11y)

- Есть: `contentDescription` — **134** вхождения по UI (иконки/картинки);
  `Modifier.semantics` — **0**; явной работы с `fontScale` — **не найдено**
  (grep пуст). В виджете `contentDescription` — 4 (§7.2).
- `rememberSaveable` ×114 — частичное сохранение состояния UI.
- Полноценный аудит TalkBack/контрастов/целей тапа — **не проводился**
  (нет инструментальных тестов и эмулятора в сессии).

### 12.4 Что читать по шаблонам тестов

- Тесты — JUnit4, в памяти, без сети и сокетов (правило проекта из
  `AGENTS.md`/заданий: парсеры — на фикстурах, `ServerSocket.accept()` — под
  запретом). Новый тест — по образцу соседнего в `app/src/test/...`.

---

## 13. Производительность: только измеримые сценарии

Benchmark-зависимости и модуль **добавлены** (R9/Q4, 13.12.2026): `benchmark/`
(macrobenchmark 1.4.1), вариант `:app:benchmark`, CI-замер холодного старта.
Baseline-профилей (§11) по-прежнему **нет** — это отдельное решение (генерация
и хранение `baseline-prof.txt`).

Измеряемые сценарии, релевантные Duo (проводить на устройстве из §11,
фиксировать цифры, а не ощущения):

1. **Холодный старт до интерактивности** `MainActivity` (мгновение первого
   кадра `HomeRoute`) — метод: `adb shell am start -W` (TimeToInitialRender).
2. **Скролл списка** (задачи/магазины/рецепты) — janky frames через
   `adb shell dumpsys gfxinfo app.duo.home.debug` на API 26 и на API 35.
3. **Рекомпозиция** — Compose Recomposition Counts (debug-режим) на экране
   «Сегодня» с тикающим статусом.
4. **Изображения**: память и время декода Base64-фото (`Base64BitmapCache`)
   и обложек Coil на экране рецептов — `adb shell dumpsys meminfo`.
5. **Камера/QR**: время от открытия `QrScannerScreen` до готовности кадра,
   поведение на слабом CPU (проверить, не дропает ли кадры executor).
6. **Firestore-слушатели**: энергопотребление/сеть при открытом «Сегодня»
   в фоне 30 мин (батарея + `NetworkStats`).
7. **Фон**: реальная периодичность `NotificationPollWorker` (15 мин) и его
   влияние на батарею — через `dumpsys jobscheduler`.
8. **Виджет**: время обновления `DuoWidget.refresh` на живом домашнем экране.

Любые «оптимизации на глаз» без цифр — не выполнять; профилировать до изменений,
сравнивать до/после на том же устройстве.

---

## 14. Монетизация (только вопросы и рамка — без решений)

**Факт:** кода покупок в репозитории **нет** — зависимость Play Billing
отсутствует (§4), `grep billing|paywall|subscription` даёт только
пользовательские категории «Подписки» в финансах (`data/model/FinanceModels.kt:18`)
и тексты UI. То есть монетизация — **тема будущего**, анализ, а не работа с кодом.

**Рамка из официального источника Play Billing Security** (§16, источник 4,
проверено 2026-12-12):

- **Проверять покупку на сервере** (`purchaseToken` → Play Developer API) **до**
  выдачи прав; не доверять клиенту; не полагаться на клиентский флаг.
- Вести учёт `purchaseToken` (уникальны, годны как ключ), обрабатывать
  **voided/отменённые** покупки, `PENDING`, acknowledge/consume вовремя.
- Логику и чувствительные данные держать на **бэкенде** (у Duo бэкенда нет —
  только Firebase; это ограничение архитектуры).
- Напоминание со страницы: с **31.08.2026** новые приложения и обновления
  обязаны использовать **Billing Library 8+** (дедлайн уже прошёл к дате
  проверки).

**Открытые вопросы владельцу (решения не принимать без него):**

1. Что именно стоит платить: Pro-функции, расширение пары, облако-бэкапы, темы?
2. Модель: разовая покупка vs подписка vs Freemium?
3. Что такое «право» — на **аккаунт** (uid) или на **пару/семью**
   (`familyId`)? Как это ломается при: расставании пары, смене владельца
   семьи, logout, восстановлении покупок на новом устройстве?
4. Отмена/возврат/истечение/повторный вход: где живёт entitlement
   (Firestore-документ? сервер?) и кто обновляет его после refund?
5. Финансы: стоимость серверов (Firebase-план), комиссия Google (30/15%),
   нужны ли юр. одобрения (для РФ-реализации — отдельно).
6. Кто верифицирует покупки без своего бэкенда (Cloud Functions?) — сейчас
   `functions/` в репо нет.

**Ответы владельца (12.12.2026):**

- **Q13:** монетизация отложена — вернуться, когда приложение будет завершено,
  по отдельной просьбе владельца.
- **Q14 (финал 12.12.2026):** **одна система прав на два SKU** — подписка и
  разовая покупка; список Pro-функций — по Q13.
- **Q15 (финал 12.12.2026):** entitlement — **на пару/семью** (покупатель-
  владелец сохраняет право после распада и привязывает к новой паре; партнёр
  теряет). Хранение: `entitlements/{uid}` (`purchaseToken`, `sku`, `familyId`,
  `state`); refund/void — сервером; restore — Play Billing + серверная сверка.
- **Q16 (финал 12.12.2026):** возвращаемся к финансам/верификации по просьбе
  владельца (Q13); порядок изучения: Play Console → Billing Library 8+ →
  Cloud Functions (верификация `purchaseToken`) → список Pro-функций.

---

## 15. Приоритетные рекомендации

Формат: **источник → почему Duo → что есть → чего нет → приоритет → риск/стоимость.**

### Критично

**R1. Автотесты правил Firestore**
- *Источник:* официальный Firebase (тестирование security rules через эмулятор) —
  страница в этой сессии **не открывалась** (см. §16, источник 7); сам факт
  отсутствия тестов — по репозиторию.
- *Почему Duo:* весь доступ к данным домов пар держится на `firestore.rules`;
  ошибка в правилах = утечка/потеря данных пары, незаметная в unit-тестах.
- *Есть:* строгие правила (§9.2), файл в репо.
- *Нет:* `firebase.json`, эмуляторных тестов, CI-шага.
- *Приоритет:* **критично** (каждый PR с правилами — ручная проверка).
- *Риск/стоимость:* стоимость — modest: локальный эмулятор + JUnit-тесты;
  риск пропуска — высокий (данные пользователей).
- *Статус (12.12.2026):* ✅ согласовано владельцем — выполнять, когда задача
  потребуется (исполняет агент, Q1).

**R2. Инструментальные и Compose-UI тесты критических путей**
- *Источник:* best practice Android (тесты на критические пользовательские
  флоу); страницы androidx-тестирования в сессии не открывались (§16).
- *Почему Duo:* зависимости `espresso`/`ui-test-junit4` уже в `app/build.gradle.kts`,
  но `app/src/androidTest` пуст — зависимости мёртвые грузят сборку.
- *Есть:* 150 unit-тестов логики.
- *Нет:* тестов на вход, сопряжение (QR), редактирование пары — флоу, где
  регресс = сломанный главный экран.
- *Приоритет:* **критично** по флоу входа/сопряжения, остальное — важно.
- *Риск/стоимость:* нужны emulator/устройство в CI (GitHub-hosted emulator
  или manual) — рост CI-времени; без этого — только локально.
- *Статус (12.12.2026):* ✅ согласовано условно (Q3) — ставить эмулятор в CI,
  если это бесплатно и не требует сторонних тарифов.

### Важно

**R3. `lint` в CI (+ форматтер по желанию)**
- *Источник:* AGP lint входит в AGP (задача по умолчанию); CI сейчас
  (`android-ci.yml`) запускает только `testDebugUnitTest` + `assembleDebug`.
- *Почему Duo:* ловит утечки resources, API-проблемы minSdk26, права.
- *Есть:* сам lint, `minSdk`-проверки частично закрыты тестами.
- *Нет:* запуска в CI; detekt/ktlint — обсуждать отдельно (не навязывать).
- *Приоритет:* **важно**. *Стоимость:* +1 шаг в workflow; риск ложных
  срабатываний — настроить baseline.
- *Статус (12.12.2026):* ✅ разрешено владельцем (Q4) — внедрять отдельной задачей.

**R4. Убрать `runBlocking` из уведомительных путей**
- *Источник:* факты кода `DuoNotifier.kt:52,54`, `DuoHardwareKeyService.kt:52`
  (чтение DataStore синхронно); официальное «не блокируй main» — общий
  принцип coroutines (страницы kotlinlang в сессии не открывались).
- *Почему Duo:* показ уведомления — на hot-path, блокировка = jank/ANR-риск.
- *Есть:* `Result`-обёртки, runCatching.
- *Нет:* кэша настроек в памяти/переноса в suspend-контекст вызывающего.
- *Приоритет:* **важно**. *Стоимость:* точечный рефакторинг; риск — низкий.

**R5. Согласовать README с фактическими тестами**
- *Факт:* README: «124 unit-теста»; фактически **150** `@Test` (§12.1).
- *Приоритет:* **важно** (доверие к документации).
- *Статус (12.12.2026):* ✅ решение владельца обновить (Q2) — **выполнено**
  (строка README: «150 unit-тестов чистой логики»).

**R6. FCM: жизненный цикл токена при logout/смене аккаунта**
- *Факты:* токен пишется (`UserRepositoryImpl.kt:103`), обновляется
  (`DuoMessagingService.kt:25`), **удаление при выходе — не найдено** (§9.5).
- *Приоритет:* **важно** — ушедший пользователь может продолжать получать
  пуши, а сервер (вне репо) шлёт по старому токену.
- *Стоимость:* небольшая; требует решения владельца о серверной стороне.
- *Статус (12.12.2026):* ✅ решение владельца — **токен при logout удалять**
  (Q5); выбран план: **клиент + воркер сейчас**, сервер (Cloud Functions) —
  когда появятся `functions/`, топики — при пересмотре серверной отправки.

**R7. Jsoup: рамки ввода URL**
- *Факты:* любой пользовательский URL, timeout 20 с, maxBodySize 3 МБ,
  нет allowlist/Rate-limit (§10.2).
- *Приоритет:* **важно** — обсудить: ограничения схемы (только http/https —
  проверить `normalize`), запрет приватных диапазонов адресов, защита от
  многократных запросов. *Стоимость:* малая; UX — не ломать.
- *Статус (12.12.2026):* ✅ согласовано частично (Q9) — **запрет приватных
  диапазонов адресов + анти-спам по частоте запросов**; allowlist схем не заказан.

### Позже

**R8. A11y-углубление:** `Modifier.semantics` (0), явные live-регионы для
статусов пары; полный TalkBack-проход — после R2.
**R9. Бенчмарки (§13)** — ✅ разрешено владельцем (Q4, 12.12.2026); добавлять
зависимости и сценарии §13 отдельной задачей, с замерами «до/после».
✅ **выполнено (13.12.2026)**: модуль `benchmark/` (macrobenchmark, androidx.benchmark
1.4.1), вариант `:app:benchmark` (копия release + `<profileable>`), холодный старт
в CI (job summary, подавление ошибки EMULATOR — числа только трендовые), скрипты
`tools/bench_start.sh`/`tools/bench_scroll.sh` для ручных сценариев 1–2 §13,
`docs/BENCHMARKS.md`. Baseline-профилей (§11) по-прежнему нет — следующий шаг R9-ряда
по желанию владельца.
**R10. `firestore.indexes.json`** — индексы запросов сейчас живут вне репо
(файл отсутствует) — риск «сломался запрос на проде»; вынести при следующей
правке запросов.
**R11. Единый путь картинок** (Coil vs `DuoBase64Image`) — только после
замеров памяти (§13.4), не раньше.
**R12. Конфликты редактирования (last-write-wins)** —
✅ решение владельца (Q7, 12.12.2026): **индикатор «изменено на другом
устройстве» нужен**; проектирование — отдельная задача.
⏸ **отложен владельцем до после релиза (13.12.2026)**; дизайн-предложение
(варианты A/B/C: чип в HomeShell + подсветка строк + опциональные updatedBy)
сохранено в переписке сессии — вернуться к пункту 5 плана после релиза.

---

## 16. Источники

Приоритет: **репозиторий > официальная документация > сэмплы > остальное**.
Даты — дата доступа в этой сессии: **2026-12-12** (все открывавшиеся страницы).

### Открыты и использованы (2026-12-12)

| # | URL | Тема | Применимость к Duo |
|---|---|---|---|
| 1 | https://developer.android.com/develop/ui/compose/bom | Compose BOM: состав, компилятор вне BOM, override, version catalog | §4.1 — как читать `composeBom = 2025.06.00` и `kotlin-compose` |
| 2 | https://developer.android.com/guide/navigation/design/type-safety | Type-safe маршруты с Navigation 2.8.0+ | §6.3 — правила маршрутов, `@Serializable`, `toRoute()` |
| 3 | https://firebase.google.com/docs/firestore/manage-data/enable-offline | Offline persistence (default on Android), кэш, **last write wins** | §9.3–9.4 — кэш 100 МБ, конфликты |
| 4 | https://developer.android.com/google/play/billing/security | Верификация покупок на сервере, PENDING/voided, Billing 8+ | §14 — рамка монетизации |
| 5 | https://developers.google.com/ml-kit/vision/barcode-scanning/android | bundled vs unbundled модель, сужение форматов, perf-советы | §8 — почему `com.google.mlkit:barcode-scanning` = модель в APK |
| 6 | https://developer.android.com/develop/ui/compose/glance | Jetpack Glance — обзор | §7.2 — базовая рамка виджета |

### Легенды/лицензии (через api.github.com, 2026-12-12)

| Репозиторий | Лицензия (SPDX) | Применимость |
|---|---|---|
| `zxing/zxing` | Apache-2.0 | `com.google.zxing:core` — генерация QR |
| `coil-kt/coil` | Apache-2.0 | coil3 — обложки рецептов |
| `jhy/jsoup` | MIT | Jsoup — импорт рецептов |

### Ссылки для дальнейшей работы — **в этой сессии не открывались**

Статус «не проверен» (не «недоступен»): страницы Firebase Security Rules
тестирования, Android test-гайдлайны, androidx releases (Compose/Glance/Hilt),
Kotlin coroutines/serialization docs, `jsoup.org`, Google Play Billing
integrate/deprecation, WorkManager и CameraX гайды, `developer.android.com/jetpack/androidx/releases/glance`,
`samples` (`googlesamples/mlkit`, Now in Android — как образец, **не** источник
версий/архитектуры для Duo). Если агенту нужен вывод с этих страниц — открыть
их заново и указать новую дату доступа; **не выдавать их содержимое по памяти
за проверенное**.

---

## 17. Вопросы владельцу (решения не принимать без него)

### 17.1. Ответы и решения владельца (зафиксированы 12.12.2026)

Легенда: ✅ — принято к исполнению; 📌 — направление принято, детали уточняются;
⏳ — ожидает пояснения/обсуждения.

| № | Решение владельца |
|---|---|
| Q1 | ✅ Эмуляторные тесты правил Firestore — согласованы; выполняет агент, когда задача потребуется. |
| Q2 | ✅ Обновить README («124» → «150») — **выполнено** в этом изменении. |
| Q3 | ✅ Эмулятор в GitHub Actions — если бесплатно и без сторонних тарифов. |
| Q4 | ✅ Разрешено: `lint` в CI с baseline (R3) и benchmark-зависимости (R9) — внедрять отдельными задачами. |
| Q5 | ✅ Токен FCM при logout — **удалять**. Выбран план «как лучше, с расчётом на будущее»: **сейчас** клиент (`signOut` → `deleteToken` + чистка документа устройства) **+** воркер (`DeviceHeartbeatWorker` при `uid == null`); **сервер** (Cloud Functions) — когда появятся `functions/`; топики — только при пересмотре серверной отправки. |
| Q6 | ✅ После logout → вход другим пользователем — **очищать** кэш Firestore и локальные данные. |
| Q7 | ⏸ Нужен индикатор «изменено на другом устройстве» (R12) — **отложен владельцем до после релиза** (13.12.2026); дизайн (варианты A/B/C) предложен. |
| Q8 | ✅ Выбран **вариант 2 + 3**: поле `ownerUid` + передача прав перед выходом + статусы семьи `active → dissolving → archived` (архив вместо удаления, персональные зеркала `members/{uid}` остаются каждому). Реализация — отдельной задачей (правила + код). |
| Q9 | ✅ Требуется запрет приватных диапазонов адресов + анти-спам по частоте (R7). |
| Q10 | ✅ Подтверждено владельцем: объём «свои события в основном календаре, содержимое чужих событий не читается, на сервер не уходит» устраивает. |
| Q11 | ✅ Нужны гарантии отсутствия PII в логах (`CrashReporter`) — постановка на проверку. |
| Q12 | ✅ Выбран **вариант A + C**: `app/google-services.json` и `app/debug.keystore` **остаются** в приватном репо (репо не меняется); владелец **лично ограничивает API-ключ в Firebase Console** (пакет `app.duo.home` + SHA-1, только нужные API) — это действие на стороне консоли, за пределами репозитория. |
| Q13 | ⏳ Монетизация отложена до завершения приложения — вернуться по просьбе владельца. |
| Q14 | ✅ Принято: **одна система прав на два SKU** (подписка + разовая «навсегда»), единый entitlement. Список Pro-функций — по Q13, когда владелец попросит. |
| Q15 | ✅ Принято: entitlement — **на пару/семью** (покупатель-владелец сохраняет право после распада и привязывает к новой паре; партнёр теряет). Схема хранения принята: документ `entitlements/{uid}` (`purchaseToken`, `sku`, `familyId`, `state`); партнёр — через совпадение семьи; refund/void — сервером; восстановление — Play Billing restore + серверная сверка. |
| Q16 | ✅ Договорились: возвращаемся, когда владелец попросит (Q13); порядок изучения (Play Console → Billing 8+ → Cloud Functions → список Pro-функций) зафиксирован в §14. |

Ниже — исходный список вопросов с пометками о статусе.

1. **Правила Firestore без автотестов** — согласовать добавление эмуляторных
   тестов (R1): кто делает и когда?
2. **README «124 теста» vs факт 150** — обновить README? (мне править его нельзя)
3. **Инструментальные тесты в CI** — ставить эмулятор в GitHub Actions или
   только локально (R2)?
4. **FCM при logout** — удалять ли токен из документа устройства? Кто чистит
   серверную очередь (сервер вне репо)?
5. **Смена аккаунта/пары** — ожидаемое поведение кэша Firestore и данных
   на устройстве после logout→login другим пользователем?
6. **Конфликты редактирования** — last-write-wins устраивает пару или нужен
   индикатор «изменено на другом устройстве» (R12)?
7. **Jsoup-URL** — нужен ли allowlist/запрет приватных адресов (R7)?
8. **Монетизация** — все вопросы §14 (модель, entitlement на аккаунт или
   семью, верификация без бэкенда).
9. **Календарь** — манифест даёт `READ/WRITE_CALENDAR`; область использования
   и ожидания приватности — подтвердить (аудит не проводился).
10. **Что в `CrashReporter`/логах** — содержимое логов не аудировалось;
    нужны ли гарантии отсутствия PII в логах?
11. **Бенчмарки и lint-baseline** — разрешаете ли добавить (R3, R9)?

---

*Составлено: 12.12.2026, ревизия репозитория `bf03c90` ветки `arena/3f9b8332-duo`.
Документ — результат аудита чтением; тесты/сборка локально не выполнялись (нет JDK).
Тем же днём внесены ответы владельца (§14, §15-статусы, §17.1) и исправлена
строка тестов в `README.md` (124 → 150) — по его прямому согласию (Q2). Второй
раунд ответов (Q5, Q8, Q10, Q12, Q14–Q16) закрыл все вопросы §17; проверка
изменений — `git diff --check` и CI в PR.*
