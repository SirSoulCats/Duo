<p align="center">
  <img src="docs/design/concept_icon_light.png" width="96" alt="Duo Light" />
  <img src="docs/design/concept_icon_dark.png" width="96" alt="Duo Dark" />
  <img src="docs/design/concept_icon_nothing.png" width="96" alt="Duo Nothing" />
  <img src="docs/design/concept_icon_cozy.png" width="96" alt="Duo Cozy" />
</p>

<h1 align="center">Duo</h1>
<p align="center">Приватное уютное приложение для двоих: задачи, покупки, рецепты, финансы, посылки, статусы заботы — и глубокая интеграция с Nothing Phone (3a) Pro.</p>

> Package: `app.duo.home` · minSdk 26 · targetSdk 35 · Kotlin 2.x · Jetpack Compose + Material 3 · Firebase (бесплатный Spark) · 0 ₽ на сторонние сервисы.

## 📲 Скачать тестовую сборку

Актуальный APK всегда здесь: **[Releases → test-latest](https://github.com/SirSoulCats/Duo/releases/tag/test-latest)** → `Duo-debug-latest.apk`. Пересобирается автоматически после каждого изменения. Настройка Firebase для первого запуска — в [`docs/SETUP.md`](docs/SETUP.md).

## Что это

Duo — семейное приложение ровно для **двух** человек под одной крышей. Оно не публикуется в Google Play: APK собирается GitHub Actions и выкладывается в **GitHub Releases**. Данные живут в Cloud Firestore (offline-first), картинки — сжатый WebP прямо в документах, пуши — FCM. Никакого платного бэкенда.

## Два мира оформления

| Standard Cozy Material 3 | Nothing OS Style |
|---|---|
| Светлая / Тёмная / Системная / AMOLED | Матовый чёрный или чистый белый |
| Material You + 8 уютных палитр + свой цвет | Точечная dot-matrix типографика, строгая геометрия |
| Скругления 20 dp, мягкие тени | Акцент `#FF0000`, красная точка статуса |
| По умолчанию на обычных Android | По умолчанию на Nothing Phone |

Переключатель **«Стиль Nothing OS (Дизайн любимой)»** в настройках переводит в её мир весь интерфейс, иконку приложения, виджет и уведомления — на любом телефоне. И наоборот: на Nothing Phone в один тап можно уйти в уютную палитру.

## Возможности Фазы 0 (текущая)

- ✅ Проект на Gradle Kotlin DSL + Version Catalog, Hilt, Navigation Compose (type-safe), DataStore, WorkManager.
- ✅ **Dual Theme Engine**: режимы темы, AMOLED, Material You, 8 палитр + Color Picker с генерацией M3-схемы, Nothing OS Mode.
- ✅ **AppIconManager**: 4 adaptive-иконки (`DuoIconLight / Dark / Nothing / Cozy`) с `<monochrome>`-слоем, авто-режим и ручной выбор.
- ✅ **DuoScreenContainer**: полупрозрачные фоновые иллюстрации (домик, травы, волны, линии; в Nothing — точечная сетка), тумблер и ползунок 0–20 %.
- ✅ **Онбординг**: вход/регистрация email+пароль → профиль (аватарка с круговой обрезкой → WebP 256², имя, ласковое обращение, цвет, ДР) → сопряжение пары.
- ✅ **Умное сопряжение**: авто-обнаружение дома с одним участником («Найдено пространство от {Имя} ❤️ — присоединиться в 1 клик»), QR-код приглашения (ML Kit сканер), 4-значный код, deep link `duo://join`.
- ✅ **Праздник пары**: конфетти + двойное «сердцебиение» вибро на обоих телефонах.
- ✅ **Мульти-девайс**: список устройств в профиле, диалог «сделать этот смартфон основным?» при входе с нового телефона, выбор основного в 1 тап, FCM-токены всех устройств, heartbeat-worker.
- ✅ Экран разрешений: уведомления, оптимизация батареи, инструкция Restricted Settings (Android 13–16).
- ✅ Каналы уведомлений под Essential Glyph: `duo_eta_home`, `duo_nudge_urgent`, `duo_parcel_ready`, `duo_timers`, `duo_general`.
- ✅ CI (debug APK + unit-тесты на каждый push) и Release (подписанный APK + GitHub Release по тегу `v*`).

Дорожная карта — в [ROADMAP.md](ROADMAP.md), архитектура и схема данных — в [ARCHITECTURE.md](ARCHITECTURE.md), установка — в [docs/SETUP.md](docs/SETUP.md), дизайн-концепты — в [docs/DESIGN.md](docs/DESIGN.md).

## Быстрый старт

```bash
# 1. Положите свой google-services.json (оба package name: app.duo.home и app.duo.home.debug)
cp ~/Downloads/google-services.json app/google-services.json

# 2. Соберите debug APK
./gradlew assembleDebug

# 3. Установите на телефон
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Подробно (Firebase, правила, keystore, секреты GitHub) — в [docs/SETUP.md](docs/SETUP.md).

## Стек

Kotlin 2.1 · Jetpack Compose (BOM 2025.06) · Material 3 · MVVM + Clean Architecture · Hilt · Coroutines/Flow · Navigation Compose · DataStore · WorkManager · Glance · CameraX + ML Kit Barcode · ZXing · Firebase Auth / Firestore / FCM · Coil · Jsoup.

## Лицензия

MIT — см. [LICENSE](LICENSE).

## Версии и релизы

Схема версий `MAJOR.MINOR.PATCH` (MAJOR — крупный релиз: `1.0.0` = Фаза 11; MINOR — завершённая фаза ROADMAP, PATCH обнуляется; PATCH — правки и фиксы между фазами), разница между скользящей `test-latest` и релизами `vX.Y.Z`, порядок выпуска — в [`docs/RELEASING.md`](docs/RELEASING.md). История изменений — [`CHANGELOG.md`](CHANGELOG.md).
