# Duo 💛

[![Android CI](https://github.com/SirSoulCats/Duo/actions/workflows/android-ci.yml/badge.svg)](https://github.com/SirSoulCats/Duo/actions/workflows/android-ci.yml)
![Kotlin](https://img.shields.io/badge/Kotlin-2.3-7F52FF?logo=kotlin&logoColor=white)
![Material 3](https://img.shields.io/badge/Material_3-You-006D3B?logo=android&logoColor=white)
![License](https://img.shields.io/badge/license-All%20Rights%20Reserved-lightgrey)

**Duo** — приватное семейное приложение «для двоих» (package: `app.duo.home`):
девушка на **Nothing Phone 3a Pro**, парень — на нескольких Android-смартфонах
под одним аккаунтом. Никаких подписок и серверов — только бесплатные лимиты
Firebase и APK из GitHub Releases.

## Два мира дизайна 🎨

| Стандарт Cozy Material 3 | Nothing OS Style |
|---|---|
| Светлая / Тёмная / Системная / AMOLED темы | AMOLED-чёрный + красный акцент `#FF0000` |
| Material You Dynamic Color + конструктор палитры (8 уютных пресетов + свой цвет) | Точечная dot-matrix типографика (Handjet) |
| Уютные полупрозрачные фоновые иллюстрации (0–20%) | Строгая геометрия и «вайб» её телефона |
| Скруглённые карточки 16–24dp, мягкие тени, хаптики | Тактильный вибро-паттерн Nothing |

Переключатель **«Стиль Nothing OS (Дизайн любимой)»** — в один тап на любом смартфоне.

## 4 переключаемые иконки 📱

Adaptive-иконки с векторным слоем `<monochrome>` (системные тематические иконки
Android 13–16 и Nothing Launcher):
`DuoIconLight` · `DuoIconDark` · `DuoIconNothing` (dot-matrix + красная точка) ·
`DuoIconCozy` (домик + сердце). Режим **«Автоматически под тему»** или любой
вариант вручную — через `activity-alias` без переустановки.

Концепты и SVG-исходники: [`docs/design/`](docs/design/concepts.svg).

## Возможности (по фазам)

- ✅ **Фаза 0** — фундамент: Dual Theme Engine, AppIconManager, cozy-фоны, навигация,
  Firebase Auth + семья (`familyId`) + мульти-девайс регистрация устройств, CI/CD.
- 🔜 Дашборд «Сегодня», задачи с Google Calendar, список покупок, рецепты,
  финансы с чеками ФНС, статусы и виджет, промокоды, посылки, вики, голосовой ввод.

Полный план — в [`ROADMAP.md`](ROADMAP.md).

## Сборка 🛠

```bash
# Debug APK (для пробы и тестовой установки)
./gradlew assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk  (applicationId app.duo.home.debug)

# Release APK (подписанный; для релизной установки)
./gradlew assembleRelease
```

Установка: скопируй APK на смартфон и открой его (нужно разрешить установку
из неизвестных источников). Test- и релизная версии стоят рядом — у debug
суффикс `.debug`.

Первый запуск требует настроить Firebase — пошаговая инструкция в
[`docs/SETUP.md`](docs/SETUP.md). Без `google-services.json` приложение
собирается, но вход в семью будет недоступен.

## Структура проекта

```
app/src/main/java/app/duo/home/
├── core/theme/        # Dual Theme Engine: OKLab-генератор схем, Nothing-стиль
├── core/icon/         # AppIconManager: activity-alias + monochrome
├── core/ui/           # DuoScreenContainer, cozy-фоны, общие компоненты
├── data/              # DataStore, Firebase Auth, Firestore (семья, устройства)
├── di/                # Hilt-модули
├── domain/model/      # ThemeSettings, MemberInfo, DeviceInfo…
└── presentation/      # Compose-экраны, ViewModels, навигация
```

Подробности — в [`ARCHITECTURE.md`](ARCHITECTURE.md) (включая схему Firestore
и Security Rules в [`firestore.rules`](firestore.rules)).

## Лицензия

Все права защищены — приложение приватное, для семьи. См. [LICENSE](LICENSE).
