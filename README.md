# 🏡 Duo

**Приватное семейное приложение для двоих.** Не для маркетов и не для всех: один APK,
два человека, общий дом в кармане — задачи, покупки, рецепты, деньги, посылки и статусы
«еду домой».

[![Android CI](https://github.com/SirSoulCats/Duo/actions/workflows/android-ci.yml/badge.svg)](https://github.com/SirSoulCats/Duo/actions/workflows/android-ci.yml)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![minSdk](https://img.shields.io/badge/minSdk-26-3DDC84?logo=android&logoColor=white)
![Цена](https://img.shields.io/badge/бюджет-0%20₽-8A5A3B)

---

## Что это

Duo — приложение для одной пары. Оно живёт на двух телефонах (а у него их несколько),
не публикуется в Google Play и не требует ни одной платной подписки. Распространение —
APK в [GitHub Releases](../../releases).

Главная идея дизайна — **два мира в одном приложении**:

| Мир | Для кого | Как выглядит |
|---|---|---|
| **Cozy Material 3** | Обычные Android-телефоны | Тёплые палитры, скруглённые карточки 16–24 dp, мягкие тени, уютные фоновые узоры |
| **Nothing OS Style** | Nothing Phone 3a Pro (и по кнопке — на любом телефоне) | AMOLED-чёрный, точечная dot-matrix типографика, строгая геометрия, акцент `#FF0000` |

Тумблер **«Стиль Nothing OS (Дизайн любимой)»** переключает всё сразу: экраны, шрифты,
карточки, иконку на рабочем столе, виджет и стиль уведомлений. Включил — и мой телефон
выглядит как её.

## Возможности

### Уже в v0.1.0 (Фаза 0)
- 🎨 **Dual Theme Engine**: Светлая / Тёмная / Системная / AMOLED + **8 уютных палитр** («Тёплый латте», «Шалфей и лес»…), свой цвет из палитры, Material You Dynamic Color.
- 🏠 **Четыре иконки приложения** — Light, Dark, Nothing, Cozy — с `activity-alias` и мгновенной сменой ярлыка на рабочем столе. Авто-режим: иконка следует за темой. Слой `<monochrome>` внутри каждой → системные тематические иконки Android 13+ и Nothing Icon Pack работают сами.
- 🖼️ **Уютные фоновые иллюстрации**: 4 авторских векторных узора (дом, травы, волны, линии), ползунок прозрачности 0–20 %, тумблер вкл/выкл.
- 🌍 **Первый запуск по устройству**: на Nothing Phone включается её мир, на остальных — Cozy.
- 📱 **Мульти-девайс**: список устройств, «основной телефон со мной» (статус и заряд отправляет только он), FCM-токен на каждое устройство.
- 🔐 **Разрешения без боли**: экран с объяснением каждого разрешения и инструкцией «Разрешить настройки с ограниченным доступом» для APK не из Play + запрос исключения из оптимизации батареи.
- 🔔 **Пять каналов уведомлений**, разделённых под Essential Glyph на Nothing Phone.
- 🧪 Unit-тесты на контраст тем и логику выбора иконки; CI собирает debug APK на каждый push.

### Дальше по фазам
Дашборд «Сегодня» → задачи с записью в Google Calendar → покупки и холодильник →
рецепты и меню → финансы с QR-чеками ФНС → статусы и экосистема Nothing (виджет,
плитки, Essential Key) → промокоды → посылки → вики/аптечка/ТО → ссылки и голос →
релиз v1.0.0. Подробно — в [ROADMAP.md](ROADMAP.md).

## Стек

Kotlin 2.2 · Jetpack Compose + Material 3 · MVVM + Clean Architecture · Hilt ·
Coroutines + Flow · Navigation Compose · DataStore Preferences · WorkManager ·
Jetpack Glance · TileService · AccessibilityService · Coil · Jsoup · ML Kit Barcode ·
Firebase (Auth, Firestore с offline persistence, FCM) · Gemini Flash (голосовой ввод).
`minSdk 26`, `targetSdk 36`.

## Структура репозитория

```
app/src/main/
  AndroidManifest.xml          # 4 activity-alias = 4 иконки
  java/app/duo/home/
    DuoApp.kt  MainActivity.kt
    data/       settings (DataStore) · device · auth · firestore
    domain/     model · repository
    ui/         theme (палитры, фабрика схем) · components · screens · navigation
    service/    каналы уведомлений · FCM
    di/         Hilt-модули
  res/
    drawable/   иконки, узоры, плитки
    mipmap-anydpi-v26/  adaptive-icon × 4
    font/       Handjet (dot-matrix) · Rounded M+ 1c
    values/ values-night/ xml/
docs/
  DESIGN.md     # концепты иконок и фонов, палитры, два мира
  SETUP.md      # Firebase, подпись, CI-секреты — по шагам
  assets/       # превью иконок и узоров
tools/iconkit/  # генераторы иконок и фонов (Python, без зависимостей от Android)
.github/workflows/  # android-ci.yml · release.yml
```

## Сборка

Нужен JDK 17 и Android SDK (compileSdk 36). Firebase **не обязателен** для локальной сборки.

```bash
# debug APK (applicationId app.duo.home.debug — ставится рядом с релизом)
./gradlew :app:assembleDebug
# файл: app/build/outputs/apk/debug/app-debug.apk
```

Чтобы включить облако, положите `google-services.json` в `app/` (см. [docs/SETUP.md](docs/SETUP.md)).
Без него приложение полностью работает офлайн: темы, настройки, задачи, списки — локально.

Тесты:

```bash
./gradlew :app:testDebugUnitTest
```

## Установка APK

1. Скачайте `duo-vX.Y.Z.apk` из [Releases](../../releases).
2. Разрешите установку из неизвестных источников для файлового менеджера/браузера.
3. Установите. Debug и release-версии **не конфликтуют** (`applicationIdSuffix = ".debug"`), обе могут стоять одновременно.
4. После установки откройте **Настройки → Разрешения** — там пошагово: уведомления, батарея и «настройки с ограниченным доступом».

## Приватность

- Никакой аналитики, рекламы и трекеров.
- Данные семьи хранятся только в вашем собственном Firebase-проекте и локально на телефонах.
- Скриншоты посылок и обложки рецептов сжимаются в WebP на устройстве и лежат в Firestore как Base64 — без Firebase Storage. Никаких временных файлов в галерее.
- Ключи и подпись живут в GitHub Secrets, не в репозитории.

## Лицензия

**All Rights Reserved.** Приложение приватное, для личного использования семьи.
См. [LICENSE](LICENSE).
