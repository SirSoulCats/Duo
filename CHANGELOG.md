# Changelog

Все заметные изменения фиксируются здесь. Формат — [Keep a Changelog](https://keepachangelog.com/ru/1.1.0/), версии — [SemVer](https://semver.org/lang/ru/).
Секция версии копируется в заметки GitHub Release автоматически (`release.yml`).

## [Unreleased]
### Запланировано
- Шаг 0.5: пак из 10 дополнительных иконок и 10 «зверо-тем» (котики, уточки, мишки…), выбираемых в настройках оформления.

## [0.1.0] - 2026-12-09

### Added
- **Фаза 0 — фундамент.** Android-проект `app.duo.home`: Gradle Kotlin DSL, Version Catalog, AGP 8.10, Kotlin 2.1, Compose BOM 2025.06, Hilt, Navigation Compose (type-safe), DataStore, WorkManager, Firebase (Auth, Firestore offline, FCM), CameraX + ML Kit, ZXing.
- **Дизайн-концепты**: 4 адаптивные иконки `DuoIconLight / DuoIconDark / DuoIconNothing / DuoIconCozy` (VectorDrawable + `<monochrome>`), PNG-концепты и SVG-превью фоновых узоров в `docs/design/`.
- **Dual Theme Engine**: Light / Dark / System / AMOLED, Material You, 8 уютных палитр («Тёплый латте», «Шалфей и лес», «Лавандовый вечер», «Морской бриз», «Персиковый закат», «Клюквенный плед», «Мятный чай», «Nothing Red/Mono») + Color Picker с генерацией гармоничной Material 3 схемы; **Nothing OS Mode** с точечной типографикой `DotMatrixText`.
- Авто-определение Nothing Phone при первом запуске (`Build.MANUFACTURER`).
- **AppIconManager**: смена иконки рабочего стола через `activity-alias`, авто-режим (под тему) и ручной выбор любой из 4.
- **DuoScreenContainer + CozyBackground**: полупрозрачные иллюстрации для разделов (домик, кухня, волны/листья, мягкие линии; точечная сетка в Nothing), тумблер и ползунок прозрачности 0–20 %.
- **Онбординг**: вход/регистрация по email, профиль с аватаркой (круговая обрезка → WebP 256×256 в Firestore), ласковое обращение, персональный цвет, дата рождения.
- **Сопряжение пары**: «Создать наш дом в Duo» (4-значный код + QR с точечным стилем), авто-обнаружение дома с одним участником, сканер QR (CameraX + ML Kit), ввод кода, deep link `duo://join`; праздничная анимация и двойное «сердцебиение» на обоих телефонах.
- **Мульти-девайс**: `devices[]` в профиле, диалог «Сделать этот смартфон основным?» при входе с нового устройства, экран «Профиль и пара» с выбором основного телефона, FCM-токены на всех устройствах, периодический `DeviceHeartbeatWorker`.
- Экран «Разрешения и фон»: уведомления, `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, инструкция по «Разрешить настройки с ограниченным доступом» через `ACTION_APPLICATION_DETAILS_SETTINGS`.
- Каналы уведомлений под Essential Glyph (`duo_eta_home`, `duo_nudge_urgent`, `duo_parcel_ready`, `duo_timers`, `duo_general`), Nothing-стиль уведомления (`DecoratedCustomViewStyle` + красная точка + короткое вибро).
- CI/CD: `android-ci.yml` (unit-тесты, debug APK как artifact, заглушка `google-services.json`), `release.yml` (подпись из секретов, GitHub Release с заметками из `CHANGELOG.md`).
- Документация: `README.md`, `ROADMAP.md`, `ARCHITECTURE.md` (схема данных + Security Rules), `docs/SETUP.md`, `docs/DESIGN.md`, `firestore.rules`.
- Unit-тесты: коды приглашений и QR-payload, даты и склонения, генератор цветовых схем.
