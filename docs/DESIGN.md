# DESIGN — концепты иконок и фонов Duo (Шаг 0.1)

## Единый мотив

**Два кольца, которые переплетаются, и сердечко в точке пересечения** — «Duo»: двое людей, у которых появилась общая часть жизни. Четвёртая, символичная иконка развивает ту же идею — домик, в котором окошко светится сердцем.

![4 иконки](design/icons_sheet.png)

| Alias | Фон | Графика | Когда включается автоматически |
|---|---|---|---|
| `DuoIconLight` | кремовый `#FFF4E6` | кольца терракота `#C9825B` + шалфей `#7FA37F`, сердце коралл `#E0585B` | светлая тема |
| `DuoIconDark` | глубокий индиго `#1B1A24` | кольца лаванда `#B9A7FF` + персик `#FFB38A` со свечением, сердце `#FF7A7A` | тёмная тема |
| `DuoIconNothing` | матовый чёрный `#000000` | кольца из 28 белых точек каждое (dot-matrix), одна красная точка `#FF0000` в центре | стиль Nothing OS |
| `DuoIconCozy` | персиковый `#F6E3D3` | домик какао `#8C5E4A`, окошко-сердце `#E0585B` со свечением | только вручную |

Исходники: `app/src/main/res/drawable/ic_fg_*.xml` (foreground 108 dp, safe zone 66 dp), `app/src/main/res/mipmap-anydpi-v26/ic_launcher_*.xml` (adaptive-icon с `<background>`, `<foreground>`, `<monochrome>`).

### Monochrome-слой
`ic_mono.xml` (кольца + сердце) и `ic_mono_cozy.xml` (домик с вырезанным сердцем) — одноцветные векторы, которые система сама перекрашивает под тематические иконки Android 13–16 и Nothing Icon Pack.

### Пример VectorDrawable (DuoIconLight, foreground)
```xml
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#00000000" android:strokeColor="#C9825B" android:strokeWidth="4.5"
        android:pathData="M30,54a15,15 0 1,0 30,0a15,15 0 1,0 -30,0" />
    <path android:fillColor="#00000000" android:strokeColor="#7FA37F" android:strokeWidth="4.5"
        android:pathData="M48,54a15,15 0 1,0 30,0a15,15 0 1,0 -30,0" />
    <group android:scaleX="0.42" android:scaleY="0.42" android:translateX="48.96" android:translateY="48.6">
        <path android:fillColor="#E0585B" android:pathData="M12,21.35l-1.45,-1.32C5.4,15.36 2,12.28 2,8.5 2,5.42 4.42,3 7.5,3c1.74,0 3.41,0.81 4.5,2.09C13.09,3.81 14.76,3 16.5,3 19.58,3 22,5.42 22,8.5c0,3.78 -3.4,6.86 -8.55,11.54L12,21.35z" />
    </group>
</vector>
```

### Та же иконка в SVG (для превью / других платформ)
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <rect width="108" height="108" rx="24" fill="#FFF4E6"/>
  <circle cx="45" cy="54" r="15" fill="none" stroke="#C9825B" stroke-width="4.5"/>
  <circle cx="63" cy="54" r="15" fill="none" stroke="#7FA37F" stroke-width="4.5"/>
  <g transform="translate(48.96 48.6) scale(0.42)">
    <path fill="#E0585B" d="M12,21.35l-1.45,-1.32C5.4,15.36 2,12.28 2,8.5 2,5.42 4.42,3 7.5,3c1.74,0 3.41,0.81 4.5,2.09C13.09,3.81 14.76,3 16.5,3 19.58,3 22,5.42 22,8.5c0,3.78 -3.4,6.86 -8.55,11.54L12,21.35z"/>
  </g>
</svg>
```

## Пак «зверо-иконок» и зверо-темы (Шаг 0.5)

Плоский kawaii-стиль: пара зверят + сердечко, крупные формы без обводок (хорошо читаются в 48 dp и в однотонном `<monochrome>`-режиме). Все 12 иконок и фигуры для фоновых узоров генерируются **из одного описания** скриптом [`tools/gen_icons.py`](../tools/gen_icons.py) (примитивы в координатах 108×108 → VectorDrawable + Kotlin pathData + PNG-превью).

![Пак иконок](design/icons_pack_sheet.png)

| Alias | Фон | Зверо-тема | Палитра (seed) |
|---|---|---|---|
| `DuoIconCats` | `#F3E9EE` | «Два котика» | пепельная роза `#A8788A` |
| `DuoIconDucks` | `#DDEFF7` | «Уточки» | солнечный `#D9A021` |
| `DuoIconBears` | `#F3E4CF` | «Мишки» | мёд и какао `#A0673F` |
| `DuoIconFoxes` | `#FFF1E3` | «Лисички» | рыжий `#D9772F` |
| `DuoIconPenguins` | `#DCEAF5` | «Пингвины» | графит и лёд `#4F6D8A` |
| `DuoIconBunnies` | `#EFE7F7` | «Зайчики» | лаванда `#9A86C9` |
| `DuoIconOtters` | `#D7EEEA` | «Выдры» | речная бирюза `#3F9A93` |
| `DuoIconWhales` | `#DCE8F7` | «Киты» | глубокий синий `#3F6FB5` |
| `DuoIconBirds` | `#EAF4FF` | «Птички» | небо и персик `#5E9FCB` |
| `DuoIconHedgehogs` | `#EDE8DA` | «Ёжики» | лесная зелень `#6F8F57` |
| `DuoIconCoffee` | `#F3E5D7` | — (бонус) | — |
| `DuoIconMoon` | `#1B1A24` | — (бонус) | — |

Monochrome-слой — только силуэты (тела, уши, сердечко), без глаз и бликов:

![Monochrome](design/icons_pack_mono_sheet.png)

**Зверо-тема** = палитра M3 из seed-цвета + фоновый узор (та же пара зверят, рассыпанная по экрану в 6 позициях с маленькими сердечками, роли `BODY / LIGHT / DETAIL / ACCENT` → разные альфы) + автоматическая смена иконки + эмодзи для пустых состояний. Выбирается в *Внешний вид → Зверо-темы*; кнопка «Без зверят» возвращает обычную палитру. В стиле Nothing OS зверо-тема не применяется (остаётся точечная сетка и красный акцент).

## Полупрозрачные фоновые иллюстрации

Рисуются на лету через Compose `Canvas` (`core/designsystem/CozyBackground.kt`), берут цвет `primary` текущей палитры, поэтому автоматически подстраиваются под тему. По умолчанию 8 % (в тёмной теме ×0.75 ≈ 6 %), ползунок 0–20 %. В Nothing-режиме все разделы получают строгую точечную сетку.

Верхний ряд — как выглядит на экране с карточками, нижний — сам узор в полную силу:

![Фоны](design/backgrounds_sheet.png)

| Раздел | `BackgroundKind` | Мотив |
|---|---|---|
| Дашборд, онбординг, профиль | `HOME` | силуэт домика с освещённым окошком, дымок, переплетающиеся линии сверху |
| Рецепты, Продукты, Холодильник | `KITCHEN` | веточки розмарина, ложка, зёрна специй, чашка с паром |
| Задачи | `TASKS` | геометрические волны внизу, листья сверху |
| Финансы, ЖКХ, разрешения | `FINANCE` | мягкие диагональные линии и «монетки» |
| Настройки, служебные | `PLAIN` | три мягкие линии |
| Nothing OS Mode (все) | — | точечная сетка 22 dp |

Отдельные превью: `design/bg_home_light.png`, `design/bg_kitchen_light.png`, `design/bg_tasks_dark.png`, `design/bg_finance_light.png`, `design/bg_nothing_dark.png` (и `*_pattern.png` — узор в полную силу).

## Типографика Nothing: `DotMatrixText`

Шрифты Nothing (NDot) закрытые, поэтому заголовки в Nothing-режиме собираются из точек на лету: текст растеризуется в крошечный битмап высотой `rows` ячеек (по умолчанию 9) с 4× суперсэмплингом, и каждая «зажжённая» ячейка рисуется кружком. Работает офлайн, уважает `contentDescription` для TalkBack.
