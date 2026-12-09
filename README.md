# Duo 💛

[![Android CI](https://github.com/SirSoulCats/Duo/actions/workflows/android-ci.yml/badge.svg)](https://github.com/SirSoulCats/Duo/actions/workflows/android-ci.yml)
[![Release](https://img.shields.io/github/v/release/SirSoulCats/Duo?include_prereleases&sort=semver)](https://github.com/SirSoulCats/Duo/releases)

Приватное семейное Android-приложение **для двоих**: дела, покупки, ужины, деньги и статусы
«я уже еду» — в одном тёплом месте. Без рекламы, без подписок, без Google Play:
только APK из GitHub Releases и бесплатные лимиты Firebase.

<p align="center">
  <img src="docs/assets/icon-concepts.png" alt="Четыре иконки Duo" width="900">
</p>

## Что уже работает (Фаза 0)

- **Два мира дизайна.** Уютный Material 3 с восемью палитрами, своим цветом, светлой/тёмной/
  системной/AMOLED темой и Material You — и строгий **Nothing OS Mode** (чёрный фон,
  dot-matrix заголовки, красный акцент `#FF0000`), который включается одним тумблером
  «Стиль Nothing OS (дизайн любимой)» на любом телефоне.
- **Авто-определение устройства.** На Nothing Phone при первом запуске сразу включается
  её стиль; на остальных — уютный светлый и Material You, если система его поддерживает.
- **Четыре иконки на выбор** (`DuoIconLight`, `DuoIconDark`, `DuoIconNothing`, `DuoIconCozy`)
  через `activity-alias`: автоматически под тему или вручную. У каждой — слой `<monochrome>`
  для тематических иконок Android 13+ и Nothing Launcher.
- **Уютные фоновые иллюстрации** под контентом каждого раздела: дом, травы и утварь,
  волны, мягкие линии, кольца. Прозрачность 0–20 % регулируется ползунком.
- **Семьи и мульти-девайс.** Firebase Auth (email/пароль), вход по коду из 6 символов,
  список телефонов участника, «основной телефон со мной» для статусов.
- **Offline-first**: Firestore с постоянным кэшем — всё открывается и без сети.

## Стек

Kotlin 2.3 · Jetpack Compose + Material 3 · MVVM + Clean Architecture · Hilt · Coroutines/Flow ·
Navigation Compose · DataStore · Firebase Auth/Firestore · WorkManager, Glance, TileService,
AccessibilityService, ML Kit, Jsoup, Coil — по мере фаз.

`minSdk 26` · `targetSdk 36` · `compileSdk 36` · package `app.duo.home`.

| | Версия | | Версия |
|---|---|---|---|
| AGP | 8.13.2 | Compose BOM | 2025.09.01 |
| Gradle | 8.14.2 | Hilt | 2.57.2 |
| Kotlin | 2.3.0 | Firebase BOM | 33.7.0 |
| KSP | 2.3.4 | DataStore / Navigation | 1.2.0 / 2.9.6 |

Статус сборки: CI зелёный, debug APK собирается (≈ 24 МБ) и лежит артефактом
`duo-debug-apk` в запуске Actions.

## Структура репозитория

```
app/src/main/java/app/duo/home/
├── core/            # тема, дизайн-система, иконки, навигация, утилиты
│   ├── theme/       # двухдвижковый генератор ColorScheme, типографика, размеры
│   ├── design/      # DuoScreenContainer, карточки, состояния, тактильный отклик
│   ├── icons/       # AppIconManager (activity-alias)
│   └── nav/         # нижняя навигация и маршруты
├── data/            # DataStore, Firestore-мапперы, репозитории
├── domain/          # модели и интерфейсы репозиториев
├── di/              # Hilt-модули
└── presentation/    # экраны и ViewModel'и (auth, home, appearance, devices, settings)
```

Документация: [ARCHITECTURE.md](ARCHITECTURE.md) · [ROADMAP.md](ROADMAP.md) ·
[docs/SETUP.md](docs/SETUP.md) · [docs/DESIGN_ICONS.md](docs/DESIGN_ICONS.md) ·
[CHANGELOG.md](CHANGELOG.md).

## Сборка

```bash
# 1. Firebase-конфиг (один раз)
cp app/google-services.json.example app/google-services.json   # затем заменить на свой из консоли Firebase
# или: bash scripts/prepare-google-services.sh  (в CI берёт из секрета)

# 2. Debug APK
./gradlew assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk  (applicationId: app.duo.home.debug)

# 3. Release APK (нужен подписанный keystore)
KEYSTORE_FILE=release.keystore KEYSTORE_PASSWORD=... KEY_ALIAS=... KEY_PASSWORD=... \
  ./gradlew assembleRelease
```

Тесты: `./gradlew testDebugUnitTest` (контраст палитр, коды приглашений, логика иконок).

> `debug`-сборка получает `applicationIdSuffix = ".debug"`, поэтому тестовая и релизная
> версии спокойно живут на одном телефоне. В Firebase Console нужно добавить **два**
> Android-приложения: `app.duo.home` и `app.duo.home.debug`.

## Установка на телефоны

1. Скачайте APK из [Releases](https://github.com/SirSoulCats/Duo/releases).
2. Разрешите установку из неизвестных источников (Android 14+ — «Разрешить установку
   приложений из этого источника»).
3. Создайте аккаунт на первом телефоне → «Создать семью» → запишите код из 6 символов.
4. На втором телефоне: тот же APK → «Присоединиться по коду».

## Приватность

- Все данные лежат в **вашем** Firebase-проекте, доступ — только у двух участников семьи
  (см. [firestore.rules](firestore.rules)).
- Настройки внешнего вида не покидают телефон: у каждого свой вкус к теме.
- Картинки в будущих фазах сжимаются на устройстве в WebP и хранятся в Firestore —
  Firebase Storage и платные функции не используются.

## Лицензия

All Rights Reserved — см. [LICENSE](LICENSE).
