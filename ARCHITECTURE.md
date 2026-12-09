# Архитектура Duo

## Слои (Clean Architecture + MVVM)

```
presentation/  — Compose UI, ViewModels, навигация (StateFlow → UiState)
      │
domain/model/  — чистые модели: ThemeSettings, MemberInfo, DeviceInfo…
      │
data/          — SettingsRepository (DataStore), AuthRepository (Firebase Auth),
                 FamilyRepository (Cloud Firestore, offline-first)
      │
di/            — Hilt (@HiltAndroidApp, @Module @InstallIn(SingletonComponent))
```

- **Offline-first**: Firestore на Android кэширует данные на диске по умолчанию —
  всё работает без интернета, синхронизация при появлении сети.
- **DI**: Hilt 2.59 + KSP.
- **Асинхронность**: Coroutines + Flow, `Task<T>.await()` мост для Firebase.

## Dual Theme Engine (`core/theme`)

| Компонент | Роль |
|---|---|
| `ThemeSettings` | mode (Light/Dark/System/AMOLED), палитра, nothingMode, фоны, иконка |
| `ColorMath` | конверсии sRGB ↔ OKLab, полярные координаты, светлота |
| `SchemeGenerator` | из одного seed-цвета строит гармоничную пару ColorScheme (light + dark), 8 пресетов + `CUSTOM_ID` (Color Picker) |
| `NothingTheme` | AMOLED-чёрный, `#FF0000`, dot-matrix шрифт Handjet в заголовках |
| `DuoTheme` | собирает всё: Material 3 + Dynamic Color (Android 12+) + AMOLED-оверрайд |
| `AppIconManager` | resolveAutoIcon / apply: `PackageManager.setComponentEnabledSetting` поверх 4 `activity-alias` |

Стартовые настройки: `ThemeSettings.defaultFor(Build.MANUFACTURER)` —
Nothing Phone получает Nothing OS стиль, остальные — Standard Cozy.

## Cozy-фоны (`core/ui`)

`DuoScreenContainer` рисует под контентом Canvas-узор (`CozyBackgrounds`) секции
(Дашборд / Рецепты / Задачи / Финансы) цветом `onBackground` с прозрачностью
из настроек (0–20%, по умолчанию 8%). Гарантированно не мешает чтению текста.

## Иконки приложения

`AndroidManifest.xml` содержит `MainActivity` (без LAUNCHER) и 4 `activity-alias`:

| Alias | Когда включается (авто-режим) |
|---|---|
| `DuoIconLight` | светлая тема (по умолчанию в манифесте) |
| `DuoIconDark` | тёмная / AMOLED |
| `DuoIconNothing` | Nothing OS Mode |
| `DuoIconCozy` | только ручной выбор |

Каждый `mipmap-anydpi-v26/ic_launcher_*.xml` — adaptive-icon с
`<background>`, `<foreground>` и **`<monochrome>`** (системные тематические
иконки Android 13–16, Nothing Icon Pack). Векторные исходники генерируются
скриптом `tools/design/generate_design_assets.py` (SVG в `docs/design/`).

## Мульти-девайс

`families/{familyId}/members/{userId}.devices[]` — список устройств участника:
`deviceId` (стабильный UUID из DataStore), `name`, `fcmToken`, `isPrimaryForStatus`,
`lastActiveAt`. Пуш-уведомления пойдут на все активные устройства партнёра,
а статус/ETA — только с устройства, отмеченного `activeStatusDeviceId`
(«Основной со мной»), чтобы телефон на зарядке не перебивал реальный статус.

Debug-сборка имеет `applicationIdSuffix = ".debug"` — тестовая и релизная
версии стоят на одном телефоне одновременно.

## Схема Cloud Firestore

```
families/{familyId}/
  members/{userId}          — name, colorArgb, activeStatusDeviceId,
                              devices[{deviceId, name, fcmToken, isPrimaryForStatus, lastActiveAt}], joinedAt
  statuses/{userId}         — statusText, emoji, etaMinutes, batteryLevel, sourceDeviceName, updatedAt
  tasks/{taskId}            — title, assigneeUid, dueDate, repeatRule, priority, tags[], subtasks[],
                              done, doneByUid, doneAt
  shoppingItems/{itemId}    — name, quantity, unit, category, checked, checkedByUid, addedFromRecipeId
  purchaseHistory/{itemId}  — name, category, lastBoughtAt, buyCount
  pantry/{itemId}           — name, expiresAt, quantity
  recipes/{recipeId}        — title, photoBase64Webp, ingredients[{name, qty, unit}], steps[],
                              sourceUrl, portions
  menuPlan/{dateId}         — date, recipeId, mealType
  expenses/{expenseId}      — title, amount, paidByUid, splitRatio, category, date, receiptFnQrRaw
  recurringPayments/{id}    — title, amount, dayOfMonth, category, active
  meterReadings/{id}        — type, value, date
  promocodes/{promoHashId}  — shop, code, discount, expiresAt, used, sourcePackage
  parcels/{parcelId}        — shop, qrImageBase64Webp, barcodeValue, pickupCodeDigits,
                              pickupAddress, comment, storageDeadline, status
  wiki/{articleId}          — title, category, content, updatedAt
  medicine/{itemId}         — name, expiresAt, quantity, purpose
  maintenance/{itemId}      — title, intervalDays, lastDoneAt, nextDueAt
  importantDates/{dateId}   — title, date, remindDaysBefore, repeatYearly
  links/{linkId}            — url, category, title, previewImageUrl
```

Изображения (QR посылок, обложки рецептов) хранятся как **Base64 WebP**
(≤800px, качество 75%, ~25–50 КБ) прямо в документах — без Firebase Storage,
в пределах бесплатных 1 ГБ и с автоматическим офлайн-кэшем.

## Security Rules

Готовые правила — в [`firestore.rules`](firestore.rules): чтение/запись
семейных данных только участниками (`exists(members/{uid})`), создать свой
профиль может любой вошедший по семейному коду. Деплой:
`firebase deploy --only firestore:rules`.

## CI/CD (GitHub Actions)

- `android-ci.yml` — на каждый push: `assembleDebug` + `testDebugUnitTest`, APK-артефакт.
- `release.yml` — на тег `v*`: подписанный release APK (keystore из Secrets),
  заметки релиза вырезаются из `CHANGELOG.md`, `gh release create`.
