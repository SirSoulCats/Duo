# Duo — приватное семейное приложение для двоих

![CI](https://github.com/SirSoulCats/Duo/actions/workflows/android-ci.yml/badge.svg)
![Версия](https://img.shields.io/badge/версия-0.1.0%20(Фаза%200)-8FAE8B)

**Duo** (`app.duo.home`) — уютное Android-приложение для пары: задачи, покупки, рецепты, финансы, статусы заботы, посылки и домашняя вики. Работает офлайн (Firestore persistence), синхронизируется между всеми смартфонами пары, распространяется только как APK из GitHub Releases (без Google Play).

- Девушка — **Nothing Phone 3a Pro** (Nothing OS Style: AMOLED, dot-matrix, акцент `#FF0000`) с возможностью переключиться на уютный Material 3.
- Парень — несколько обычных Android-смартфонов под одним аккаунтом (Material 3, Dynamic Color, мульти-девайс синхронизация) с кнопкой «Перейти на её дизайн».

## Фичи (по фазам)

- **Дашборд «Сегодня»** — статус партнёра, задачи, ужин, посылки, промокоды, даты, баланс.
- **Задачи** — приоритеты, теги, подзадачи, повторения, ротация, «Подпихнуть», авто-запись в личный Google Calendar.
- **Покупки и Холодильник** — realtime, сортировка по отделам, режим «В магазине», подсказки из истории, «Съешь меня скоро».
- **Рецепты и Меню** — импорт по ссылке (Jsoup + schema.org/Recipe), масштабирование порций, кулинарные таймеры в 1 тап, план меню.
- **Финансы и ЖКХ** — Splitwise Lite 50/50, офлайн-сканер QR чеков РФ (ФНС), повторяющиеся платежи, показания счётчиков.
- **Статусы и Nothing-экосистема** — «Еду домой» с ETA, батарея, тихие часы, универсальный Glance-виджет (4 вкладки), плитки в шторке, Essential Key.
- **Промокоды** — авто-парсер из уведомлений/SMS, дедупликация, пуш за 24ч.
- **Посылки и ПВЗ** — скриншот QR, ML Kit, 3-значный код WB, полноэкранный показ на 100% яркости.
- **Вики, Аптечка, ТО, Радар дат** — размеры, техпаспорт, QR гостевого Wi-Fi, сроки лекарств, расходники, обратные отсчёты.
- **Ссылки и Голос** — перехват `ACTION_SEND`, Open Graph превью, голос → Gemini Flash (free tier) → раскладка в Продукты/Задачи/Расходы.

## Дизайн-система: два мира

- **Авто-определение:** `Build.MANUFACTURER == "Nothing"` → Nothing OS Style по умолчанию; остальные → Standard Cozy Material 3.
- **Темы:** Светлая / Тёмная / Системная / AMOLED Black + 8 уютных пресетов + свой цвет (генерация Material 3 схемы) + Dynamic Color.
- **Тумблер «Перейти на её дизайн (Nothing OS Mode)»** — весь UI, виджет, иконка и стиль уведомлений переходят в Nothing-стиль.
- **4 иконки** (`activity-alias` + `<monochrome>` для Android 13–16): Светлая / Тёмная / Nothing / Символичная. Авто-подбор под тему или ручной выбор.
- **Уютные фоны** — полупрозрачные Canvas-паттерны (5–10% opacity, ползунок 0–20%, тумблер вкл/выкл).

Концепты: [`docs/CONCEPTS.md`](docs/CONCEPTS.md), PNG в [`docs/concepts/`](docs/concepts/), SVG в [`docs/concepts/svg/`](docs/concepts/svg/).

## Скриншоты концептов

| Иконки | Фоны |
|---|---|
| `docs/concepts/icon_light.png` · `icon_dark.png` · `icon_nothing.png` · `icon_cozy.png` | `docs/concepts/bg_dashboard.png` · `bg_recipes.png` · `bg_tasks.png` · `bg_finance.png` |

`docs/concepts/` содержит PNG-превью, `docs/concepts/svg/` — чистые SVG, а рабочие
ресурсы лежат в `app/src/main/res/drawable/` (VectorDrawable, монохром-слои).
Подробности палитры и мотивов — в [`docs/CONCEPTS.md`](docs/CONCEPTS.md).

## Структура

```
app/src/main/java/app/duo/home/
  core/         # theme, datastore, di, notifications, common
  data/         # auth, family, repositories (Firestore)
  presentation/ # main (BottomBar), settings, auth, components
  widget/       # Glance-виджет (Фаза 6)
docs/           # SETUP, concepts
.github/workflows/  # CI + Release
```

Подробно: [`ARCHITECTURE.md`](ARCHITECTURE.md), [`ROADMAP.md`](ROADMAP.md), [`docs/SETUP.md`](docs/SETUP.md).

## Сборка и установка

Требуется JDK 17 и Android SDK (compileSdk 35).

```bash
# 1. Положите google-services.json в app/ (см. docs/SETUP.md)
# 2. Соберите debug APK (Gradle 8.11.1 + JDK 17):
gradle assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

`gradle/wrapper/gradle-wrapper.jar` не хранится в репозитории: CI ставит
Gradle 8.11.1 через `gradle/actions/setup-gradle` и собирает напрямую.
Хотите локальный `./gradlew` — выполните один раз `gradle wrapper --gradle-version 8.11.1`.

Готовый debug APK с последней зелёной сборки лежит в артефактах GitHub Actions:
Actions → последний успешный run → `duo-debug-apk`.

Debug-сборка имеет `applicationIdSuffix = ".debug"` — релизная и тестовая версии стоят на одном телефоне одновременно.

Релиз: поставьте тег `v*` (например `v0.1.0`) — CI соберёт подписанный APK и создаст GitHub Release с заметками из `CHANGELOG.md`. Подпись — через GitHub Secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`, `GOOGLE_SERVICES_JSON_BASE64`).

## Бесплатная архитектура (0 ₽)

- Без Firebase Storage: картинки сжимаются в WebP (≤800px, q75, ~25–50 КБ) и хранятся Base64 в полях Firestore (лимит 1 ГБ).
- Без платных Cloud Functions: уведомления — Firestore Realtime-слушатель + WorkManager + прямые FCM HTTP v1 (OAuth2 из защищённого конфига семьи).
- Gemini Flash — только для голосового ввода (free tier), ключ в защищённом документе Firestore или в настройках, не в коде.

## Лицензия

All Rights Reserved. Приватное семейное приложение, не для публичного распространения.
