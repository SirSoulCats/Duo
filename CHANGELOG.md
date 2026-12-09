# Changelog

Все заметные изменения фиксируются здесь. Формат — [Keep a Changelog](https://keepachangelog.com/ru/1.1.0/), версии — [SemVer](https://semver.org/lang/ru/).
Секция версии копируется в заметки GitHub Release автоматически (`release.yml`).

## [Unreleased]
### Добавлено
- Шаг 0.5: пак из 12 «зверо-иконок» (котики, уточки, мишки, лисички, пингвины, зайчики, выдры, киты, птички, ёжики, кофе, луна) с monochrome-слоем; генератор `tools/gen_icons.py`.
- 10 зверо-тем в «Внешнем виде»: палитра + фоновый узор с парой зверят + автоматическая иконка.
- Тестовые сборки публикуются в GitHub Releases (`test-latest`) после каждого изменения; общий ключ подписи debug-сборок.
- Шрифты Nothing-режима: точечный **Handjet** для заголовков (в духе Ndot) и **JetBrains Mono** для подписей/цифр — оба SIL OFL, с кириллицей (`app/src/main/res/font/`, лицензии в `docs/licenses/`).
- Раздел «Настройки → Разработчику» (`DevScreen`): **тестовая половинка** «Алиса (тест)» — виртуальный партнёр на одном телефоне (дом считается полным, карточка партнёра, прозвище «от неё»), без записей на сервере; ручной сброс состояния с перезапуском; выход; информация о сборке/uid/familyId; последний сбой.
- `DevResetGuard`: до завершения Фазы 3 каждая новая сборка (`versionCode + GIT_SHA`) сбрасывает локальное состояние — выход из аккаунта, DataStore/SharedPreferences, кэш Firestore, файлы. `android:allowBackup="false"`, чтобы Android не восстанавливал старые данные при переустановке.

### Изменено
- Прозвище теперь даёт только партнёр: поле «Ласковое обращение» убрано из онбординга и профиля; в «Профиль и пара» видно, как партнёр называет вас, а на главном экране приветствие идёт по этому прозвищу.

### Исправлено
- Чёрный (невидимый) текст в тёмных темах: `DuoScreenContainer` и `DuoCard` теперь явно задают цвет контента (`onBackground` / `onSurface`); `Scaffold` с прозрачным фоном получил `contentColor`.
- Заголовки Nothing-режима больше не рисуются «самодельной» точечной растеризацией (`DotMatrixText` оставлен только как резерв) — используется настоящий шрифт.
- Отступы и переносы: кнопки «Копировать»/«Отправить» не переносят текст, названия палитр и зверо-тем не обрезаются, строки настроек (AMOLED Black, Material You) не наезжают на подписи.
- Падение после входа: `Member.uid` конфликтовал с `@DocumentId` при чтении `users/{uid}`; добавлен безопасный десериализатор и диалог отчёта о сбое (`CrashReporter`).
- Смена иконки приложения откладывается до сворачивания (`MainActivity.onStop`), иначе Android закрывал приложение.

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
