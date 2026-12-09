# Концепты Duo — иконки и фоны

Шаг 0.1. Один визуальный язык для обоих миров: **домик пары + сердце**.
Все четыре иконки — это один силуэт в четырёх характерах, поэтому
переключение иконки в настройках не «ломает» узнаваемость приложения.

## Иконки

| Вариант | Превью | SVG | VectorDrawable | Когда включается |
|---|---|---|---|---|
| `DuoIconLight` | `icon_light.png` | [`svg/icon_light.svg`](concepts/svg/icon_light.svg) | `ic_launcher_foreground_light.xml` | Светлая тема (авто) |
| `DuoIconDark` | `icon_dark.png` | [`svg/icon_dark.svg`](concepts/svg/icon_dark.svg) | `ic_launcher_foreground_dark.xml` | Тёмная тема / AMOLED (авто) |
| `DuoIconNothing` | `icon_nothing.png` | [`svg/icon_nothing.svg`](concepts/svg/icon_nothing.svg) | `ic_launcher_foreground_nothing.xml` | Nothing Mode (авто) |
| `DuoIconCozy` | `icon_cozy.png` | [`svg/icon_cozy.svg`](concepts/svg/icon_cozy.svg) | `ic_launcher_foreground_cozy.xml` | Вручную |

**Палитра**

| Роль | Светлая | Тёмная | Nothing |
|---|---|---|---|
| Фон | `#FDF6EC` (крем) | `#131A2B` (глубокий синий) | `#000000` (матовый чёрный) |
| Домик 1 | `#8FAE8B` (шалфей) | `#E8A857` (тёплое свечение) | `#FFFFFF` точки |
| Домик 2 | `#E8B79A` (персик) | `#A79BD4` (лаванда) | `#FFFFFF` точки |
| Акцент | `#FFF8EE` (окно/сердце) | `#FFF4D8` (окно/сердце) | `#FF0000` (точка) |

**Themed icons (Android 13–16).** У каждой adaptive-иконки есть слой
`<monochrome>`: системная тема и Nothing Icon Pack перекрашивают силуэт
домиков в один цвет, а красная точка в Nothing-варианте остаётся акцентом бренда.

## Фоны разделов

Все фоны — **Canvas-рисование**, не картинки: нулевой вес APK, любой размер экрана,
цвет берётся из текущей схемы, прозрачность — из ползунка (0–20%).

| Раздел | Мотив | Файл-превью | Где в коде |
|---|---|---|---|
| Дашборд | Дом с освещённым окном + тропинки | `bg_dashboard.png` | `CozySection.DASHBOARD` |
| Рецепты и продукты | Травы, специи, кастрюля с паром | `bg_recipes.png` | `CozySection.RECIPES` |
| Задачи | Волны и листья | `bg_tasks.png` | `CozySection.TASKS` |
| Финансы и ЖКХ | Мягкие линии, столбики, монеты | `bg_finance.png` | `CozySection.FINANCE` |

По умолчанию прозрачность 6% в тёмной теме и 8% в светлой — текст остаётся
максимально читаемым. Ползунок в настройках масштабирует эту базу.

## Как это устроено в коде

```
core/theme/Color.kt          — 8 уютных пресетов (seed + rgb для тестов)
core/theme/ColorMath.kt      — генерация гармоничной M3-схемы + контраст WCAG
core/theme/Theme.kt          — DuoTheme: тема + палитра + Nothing Mode + Dynamic Color
core/common/AppIconManager.kt — переключение activity-alias (авто/вручную)
presentation/components/CozyBackground.kt — Canvas-паттерны разделов
presentation/components/DuoScreenContainer.kt — обёртка экрана (градиент + фон)
```

Все восемь пресетов проходят проверку контраста (тест `ColorSchemeFromSeedTest`):
акцент на фоне ≥ 4.5:1, основной текст ≥ 7:1 — и в светлой, и в тёмной теме.
