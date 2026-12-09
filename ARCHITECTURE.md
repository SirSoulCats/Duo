# ARCHITECTURE — Duo

## Слои (MVVM + Clean Architecture)

```
┌─────────────────────────────────────────────────────┐
│ Presentation (presentation/)                        │
│  Compose UI + ViewModel (Hilt), Navigation Compose  │
│  DuoScreenContainer (фоны), Theme Engine            │
├─────────────────────────────────────────────────────┤
│ Domain (core/common + use cases, по фазам)          │
│  Модели, интерфейсы репозиториев, правила (ETA,     │
│  дедупликация промокодов, списание холодильника)    │
├─────────────────────────────────────────────────────┤
│ Data (data/)                                        │
│  Firestore (offline persistence), DataStore,        │
│  FCM, ML Kit, Jsoup, Gemini, CalendarContract       │
├─────────────────────────────────────────────────────┤
│ Platform                                            │
│  Glance Widget, TileService, AccessibilityService,  │
│  NotificationListener, WorkManager, BroadcastReceiver│
└─────────────────────────────────────────────────────┘
```

- **DI:** Hilt (`@HiltAndroidApp`, `@Module`, `@Provides`).
- **Async:** Coroutines + Flow (realtime-слушатели Firestore → `Flow`).
- **Offline-first:** Firestore persistence включён по умолчанию; DataStore для темы/иконки/настроек; всё работает без сети.
- **Изображения:** WebP ≤800px q75 (~25–50 КБ) → Base64 в поле документа (без Firebase Storage, в пределах 1 ГБ).
- **Уведомления:** раздельные `NotificationChannel` (`duo_eta_home`, `duo_nudge_urgent`, `duo_parcel_ready`, `duo_timers`) для Glyph; FCM HTTP v1 + Firestore listener + WorkManager.

## Модули (Фаза 0)

| Пакет | Ответственность |
|---|---|
| `core.theme` | `DuoTheme`, `CozyPresets` (8 пресетов), `NothingOsTheme`, Dynamic Color, генератор схемы из своего цвета |
| `core.datastore` | `PreferencesRepository` (тема, пресет, свой цвет, Nothing Mode, иконка, фоны, familyId, deviceId) |
| `core.di` | Hilt-модули (DataStore, Firebase, Dispatcher) |
| `core.notifications` | Каналы, стили уведомлений (Nothing DecoratedCustomViewStyle), вибро-паттерны |
| `core.common` | `DeviceDetector` (Nothing?), `AppIconManager`, `ImageCompressor` (WebP+Base64), `ReceiptQrParser`, `PromoParser` (по фазам) |
| `data.auth` | `AuthRepository` (email/password, регистрация устройства) |
| `data.family` | `FamilyRepository` (`members`, `statuses`, `devices`) |
| `presentation.main` | `MainActivity`, `DuoNavHost`, `BottomBar` |
| `presentation.settings` | Внешний вид (тема/пресеты/цвет/Nothing тумблер), Иконки (авто/ручной), Устройства, Разрешения (Restricted Settings) |
| `presentation.auth` | Вход/регистрация, ввод `familyId` |
| `presentation.components` | `DuoScreenContainer`, `CozyBackground`, карточки, Empty/Error/Loading |
| `widget` | Glance-виджет (Фаза 6) |

## Схема Firestore

```
families/{familyId}/
  members/{userId}        # имя, цвет аватара, activeStatusDeviceId, devices[{deviceId,name,fcmToken,lastActiveAt}]
  statuses/{userId}       # statusText, emoji, etaMinutes, batteryLevel, sourceDeviceName, updatedAt
  tasks/{taskId}          # title, assigneeUid, dueDate, repeatRule, priority, tags[], subtasks[], done, doneByUid, doneAt
  shoppingItems/{itemId}  # name, quantity, unit, category, checked, checkedByUid, addedFromRecipeId
  purchaseHistory/{itemId}# name, category, lastBoughtAt, buyCount
  pantry/{itemId}         # name, expiresAt, quantity
  recipes/{recipeId}      # title, photoBase64Webp, ingredients[{name,qty,unit}], steps[], sourceUrl, portions
  menuPlan/{dateId}       # date, recipeId, mealType
  expenses/{expenseId}    # title, amount, paidByUid, splitRatio, category, date, receiptFnQrRaw
  recurringPayments/{paymentId} # title, amount, dayOfMonth, category, active
  meterReadings/{readingId}# type, value, date
  promocodes/{promoHashId} # shop, code, discount, expiresAt, used, sourcePackage
  parcels/{parcelId}      # shop, qrImageBase64Webp, barcodeValue, pickupCodeDigits, pickupAddress, comment, storageDeadline, status
  wiki/{articleId}        # title, category, content, updatedAt
  medicine/{itemId}       # name, expiresAt, quantity, purpose
  maintenance/{itemId}    # title, intervalDays, lastDoneAt, nextDueAt
  importantDates/{dateId} # title, date, remindDaysBefore, repeatYearly
  links/{linkId}          # url, category, title, previewImageUrl
```

Мульти-девайс: пуши — на ВСЕ активные устройства партнёра (`devices[].fcmToken`); батарея/ETA — только с `activeStatusDeviceId` (или последнего активного), чтобы телефон на зарядке дома не перебивал статус.

## Firestore Security Rules (готовые)

```javascript
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    function isSignedIn() { return request.auth != null; }
    function isMember(familyId) {
      return isSignedIn() &&
        exists(/databases/$(database)/documents/families/$(familyId)/members/$(request.auth.uid));
    }
    match /families/{familyId} {
      allow read, write: if isMember(familyId);
      // Создание семьи — только залогиненным пользователем при регистрации
      // (первый member создаётся из приложения после Auth).
    }
    match /{document=**} {
      allow read, write: if false; // deny by default
    }
  }
}
```

> Примечание: при создании новой семьи клиент сначала создаёт `families/{familyId}/members/{uid}` — для этого в правилах выше нужно разрешить `create` на `families/{familyId}` для залогиненного пользователя. Полный вариант с проверкой `familyId` из документа — в `docs/SETUP.md`.

## Ключевые решения

- **Dual Theme Engine:** `ThemeMode (SYSTEM/LIGHT/DARK/AMOLED)` × `CozyPreset (8)` × `NothingOsMode (bool)` × `CustomSeedColor (ARGB?)` + Dynamic Color. Nothing Mode форсирует AMOLED + dot-matrix + `#FF0000`.
- **Иконки:** 4 `activity-alias` (`DuoIconLight/Dark/Nothing/Cozy`) + `<monochrome>` в каждом adaptive-icon. `AppIconManager` переключает по теме или ручному выбору.
- **Фоны:** `DuoScreenContainer` рисует Canvas-паттерн под контентом (opacity 0–20%, по умолчанию 6–8%), цвет — из текущей схемы.
- **Чек ФНС:** парсинг `t=20251209T120000&s=1450.50&fn=1234567890123456&i=1&fp=...` → сумма + дата в поля расхода.
- **Сборки:** `debug` с `applicationIdSuffix = ".debug"` (тест + релиз одновременно).
