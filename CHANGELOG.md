# Changelog

Все заметные изменения проекта Duo. Формат — [Keep a Changelog](https://keepachangelog.com/ru/1.1.0/),
версии — [SemVer](https://semver.org/lang/ru/).

## [0.1.0] — 2026-12-09 · Фаза 0

### Добавлено

- Каркас Android-проекта: Gradle Kotlin DSL, Version Catalog (`gradle/libs.versions.toml`),
  wrapper 8.14.2, `minSdk 26`, `targetSdk 36`, `compileSdk 36`, package `app.duo.home`.
- **Dual Theme Engine**: светлая, тёмная, системная и AMOLED темы; 8 уютных палитр
  («Тёплый латте», «Шалфей и лес», «Лавандовый вечер», «Морской бриз», «Nothing Red/Mono»,
  «Утренний мёд», «Мятный чай», «Вишнёвый пирог») и свой цвет с генерацией полной
  Material 3 `ColorScheme` из одного HSL-семечка.
- **Nothing OS Mode** — тумблер «Стиль Nothing OS (дизайн любимой)»: матовый чёрный фон,
  моноширинные dot-matrix заголовки с широким трекингом, акцент `#FF0000`, красные
  точки-индикаторы, почти прямые углы и тонкие обводки вместо теней.
- Автоопределение устройства при первом запуске: на Nothing Phone сразу включается её стиль,
  на остальных — уютная светлая тема и Material You (Android 12+).
- **Четыре адаптивных иконки** (`DuoIconLight`, `DuoIconDark`, `DuoIconNothing`, `DuoIconCozy`)
  со слоем `<monochrome>`, переключение через `activity-alias` + `PackageManager`,
  режимы «автоматически под тему» и «выбрать вручную».
- **Уютные фоновые иллюстрации** (`VectorDrawable`): дом, кухонная утварь, волны, финансы,
  кольца Duo. Прозрачность 0–20 %, тумблер включения, тонирование под текущую палитру.
- Дизайн-система: `DuoScreenContainer`, карточки 22 dp / 6 dp, `DuoTheme.dimens`,
  тактильный отклик (`DuoHaptics`), состояния Loading / Empty / Error, Snackbar.
- Навигация: BottomBar на 5 разделов + экраны «Настройки», «Внешний вид», «Мои устройства».
- Firebase Auth (email/пароль) с русскими текстами ошибок, создание семьи, вход по
  коду приглашения из 6 символов, документы `users/{uid}`, `families/{familyId}`,
  `families/{familyId}/members/{uid}`.
- Мульти-девайс: массив `devices[]` с `deviceId`, `fcmToken`, `isPrimaryForStatus`,
  `lastActiveAt`, выбор «основного телефона со мной».
- Offline-first: постоянный кэш Firestore, настройки темы в DataStore.
- CI/CD: `android-ci.yml` (unit-тесты + debug APK + артефакт), `release.yml`
  (тег `v*` → подписанный APK и GitHub Release), скрипт подготовки `google-services.json`.
- Документация: `README.md`, `ARCHITECTURE.md` (слои, схема Firestore), `ROADMAP.md`,
  `docs/SETUP.md`, `docs/DESIGN_ICONS.md`, `firestore.rules`.
- Unit-тесты: контраст всех палитр в обеих темах (WCAG), генерация и валидация кодов
  приглашений, логика выбора иконки.

### Проверено

- CI (GitHub Actions, Android CI) — **зелёный**: `testDebugUnitTest assembleDebug` проходит,
  артефакт `duo-debug-apk` (~24 МБ) собирается на `ubuntu-latest` + JDK 21 + Android SDK 36.

### Технические детали

- `applicationIdSuffix = ".debug"` — debug и release живут на телефоне одновременно.
- Версии: AGP 8.13.2 · Gradle 8.14.2 · Kotlin 2.3.0 · KSP 2.3.4 · Hilt 2.57.2 ·
  Compose BOM 2025.09.01 · Firebase BOM 33.7.0 · DataStore 1.2.0 · Navigation 2.9.6.
- Hilt 2.57 читает Kotlin-метаданные только до 2.2, поэтому `kotlin-metadata-jvm`
  принудительно поднят до версии Kotlin через `resolutionStrategy` в `app/build.gradle.kts`.
- Иконка рабочего стола синхронизируется с темой через `LaunchedEffect` в `AppRoot`
  и не мигает при переключении: сначала включается новый alias, затем гасятся остальные.
