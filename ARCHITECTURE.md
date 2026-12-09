# Duo · Архитектура

## 1. Принципы

1. **Offline-first.** Любое действие сначала попадает в локальное хранилище (DataStore/Room)
   и уже потом — в Firestore. Firestore persistence включён (100 МБ), поэтому приложение
   одинаково ведёт себя в метро и дома.
2. **Два мира — это данные, а не код.** Тема, палитра, «Nothing-режим» и иконка — это
   поля `AppearanceSettings`. Экраны читают токены из `DuoTheme`, поэтому переключение
   мира не требует ни одной ветки `if (nothing) …` в вёрстке.
3. **Один APK — два человека.** Никаких `buildFlavor` для «её» и «его» версий: различие
   только в настройках и в том, на каком телефоне установлено.
4. **Бесплатно навсегда.** Никакого Firebase Storage и Cloud Functions: изображения
   сжимаются в WebP на устройстве и живут в полях документов Firestore (Base64).
5. **Ничего не ломается без облака.** Firebase опционален (`FirebaseClient.isConfigured`):
   темы, задачи, списки, настройки работают офлайн полностью.

## 2. Слои

```
┌──────────────────────────────────────────────────────────────────┐
│ presentation (Compose)                                           │
│  ui/screens/**  ·  ui/components/**  ·  ui/navigation/**          │
│  ViewModel (StateFlow<UiState>) — без Android-контекста в логике │
└───────────────▲───────────────────────────────┬──────────────────┘
                │ UiState / события            │ вызовы use-case-методов
┌───────────────┴───────────────────────────────▼──────────────────┐
│ domain                                                            │
│  model/ (DuoUser, DuoStatus, DeviceInfo, AppearanceSettings)      │
│  repository/ (интерфейсы: Appearance, Device, Auth, Family, …)    │
└───────────────▲───────────────────────────────┬──────────────────┘
                │ реализация                   │
┌───────────────┴───────────────────────────────▼──────────────────┐
│ data                                                              │
│  settings/  DataStore Preferences (тема, иконка, узор)            │
│  device/    ID устройства, «основной телефон со мной»             │
│  auth/      Firebase Auth (email/password) + семья по коду        │
│  firestore/ FamilyRepository (realtime-слушатели), FirebaseClient │
└──────────────────────────────────────────────────────────────────┘
```

Правила:
- `presentation` не знает про Firebase и `PackageManager` напрямую (кроме `AppIconManager`
  — это UI-инфраструктура, она в `ui/`).
- `domain` — чистый Kotlin, легко тестируется (см. `app/src/test/.../domain`).
- `data` — единственное место, где живут `FirebaseFirestore`, `DataStore`, `Build`.

## 3. Ключевые компоненты

| Компонент | Файл | Ответственность |
|---|---|---|
| `DuoApp` | `DuoApp.kt` | `@HiltAndroidApp`, первый запуск (мир по производителю), каналы |
| `MainActivity` | `MainActivity.kt` | Сплэш, edge-to-edge, контраст статусбара, `DuoTheme` |
| `DuoTheme` | `ui/theme/DuoTheme.kt` | Выбор мира, схемы, типографики, форм; `CompositionLocal` с доп. токенами |
| `ThemePaletteFactory` | `ui/theme/ThemePaletteFactory.kt` | Строит Material 3 `ColorScheme` из одного семени (или пресета) |
| `AppIconManager` | `ui/AppIconManager.kt` | Включение/выключение `activity-alias`, подсказка про лаунчер |
| `DuoScreenContainer` | `ui/components/` | Подложка + узор + контент |
| `AppearanceRepository` | `data/settings/` | DataStore: тема, палитра, иконка, прозрачность узора |
| `DeviceRepository` | `data/device/` | `deviceId`, имя, «основное устройство», FCM-токен |
| `AuthRepository` | `data/auth/` | Вход, создание семьи, код-приглашение |
| `FamilyRepository` | `data/firestore/` | Realtime-члены семьи, статусы, профиль |
| `DuoNotificationChannels` | `service/` | 5 каналов под Essential Glyph и Live Updates |

## 4. Как работает смена иконки

```kotlin
// 1. В манифесте — четыре алиаса с разными иконками и одним targetActivity
<activity-alias android:name=".MainActivity.Nothing"
    android:icon="@mipmap/ic_launcher_nothing" android:enabled="false" …>

// 2. Включаем нужный, гасим остальные (DONT_KILL_APP — приложение не перезапускается)
pm.setComponentEnabledSetting(ComponentName(pkg, "$pkg.MainActivity.Nothing"), ENABLED, DONT_KILL_APP)
pm.setComponentEnabledSetting(ComponentName(pkg, "$pkg.MainActivity.Light"), DISABLED, DONT_KILL_APP)
```

`<monochrome>` внутри каждого `adaptive-icon` — это отдельный вектор, залитый одним цветом.
Система сама перекрашивает его под обои (Material You themed icons) и под Nothing Icon Pack,
поэтому «тематические иконки» работают без нашего участия.

## 5. Схема данных Firestore

```
families/{familyId}                    # familyId = 6-символьный код-приглашение
  memberUids: [uid, uid]
  createdAt, createdBy

  members/{userId}
    uid, email, displayName, avatarColor, emoji
    activeStatusDeviceId            # какое устройство публикует статус сейчас
    devices: [{ deviceId, name, model, manufacturer, fcmToken,
                isPrimaryForStatus, appVersion, lastActiveAt }]

  statuses/{userId}
    statusText, emoji, presetKey, etaMinutes
    batteryLevel, isCharging, sourceDeviceName, sourceDeviceId, quietHours, updatedAt

  tasks/{taskId}            title, assigneeUid, dueDate, repeatRule, priority, tags[],
                            subtasks[], done, doneByUid, doneAt
  shoppingItems/{itemId}    name, quantity, unit, category, checked, checkedByUid, addedFromRecipeId
  purchaseHistory/{itemId}  name, category, lastBoughtAt, buyCount
  pantry/{itemId}           name, expiresAt, quantity
  recipes/{recipeId}        title, photoBase64Webp, ingredients[], steps[], sourceUrl, portions
  menuPlan/{dateId}         date, recipeId, mealType
  expenses/{expenseId}      title, amount, paidByUid, splitRatio, category, date, receiptFnQrRaw
  recurringPayments/{id}    title, amount, dayOfMonth, category, active
  meterReadings/{id}        type, value, date
  promocodes/{promoHashId}  # id = sha1(shop + code) → дедупликация между телефонами
                            shop, code, discount, expiresAt, used, sourcePackage
  parcels/{parcelId}        shop, qrImageBase64Webp, barcodeValue, pickupCodeDigits,
                            pickupAddress, comment, storageDeadline, status
  wiki/{articleId}          title, category, content, updatedAt
  medicine/{itemId}         name, expiresAt, quantity, purpose
  maintenance/{itemId}      title, intervalDays, lastDoneAt, nextDueAt
  importantDates/{dateId}   title, date, remindDaysBefore, repeatYearly
  links/{linkId}            url, category, title, previewImageUrl
  timers/{timerId}          label, endsAt, recipeId, stepIndex
```

Все документы содержат `updatedAt` (server timestamp) и `schemaVersion` для мягкой миграции.

## 6. Firestore Security Rules

Готовые правила: доступ только участникам семьи, никого больше. Скопируйте в
Firebase Console → Firestore → Rules.

```javascript
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {

    function signedIn() { return request.auth != null; }

    // Участник семьи = uid есть в memberUids
    function isMember(familyId) {
      return signedIn()
        && familyId is string
        && request.auth.uid in get(/databases/$(database)/documents/families/$(familyId)).data.memberUids;
    }

    match /families/{familyId} {
      // Читать может участник; создавать — любой авторизованный (первый вход = новая семья)
      allow read: if signedIn() && request.auth.uid in resource.data.memberUids;
      allow create: if signedIn()
        && request.auth.uid in request.resource.data.memberUids
        && request.resource.data.memberUids.size() <= 4;
      // Присоединение по коду: добавляем себя в memberUids
      allow update: if signedIn()
        && request.resource.data.memberUids.hasAll(resource.data.memberUids)
        && request.resource.data.memberUids.size() <= 4
        && request.resource.data.memberUids.hasAny([request.auth.uid]);
      allow delete: if false;

      match /members/{userId} {
        allow read, create, update: if isMember(familyId);
        allow delete: if isMember(familyId) && userId == request.auth.uid;
      }

      // Всё остальное — по шаблону: члены семьи читают и пишут, остальные нет
      match /{collection}/{docId} {
        allow read, create, update: if isMember(familyId) && collection != 'families';
        allow delete: if isMember(familyId) && collection != 'families';
      }
    }

    // Профиль пользователя: только свой
    match /users/{userId} {
      allow read, write: if signedIn() && request.auth.uid == userId;
    }

    // Приватные ключи (Gemini) — только владельцу семьи, читать нельзя никому кроме
    // доверенной записи (ключ вводится вручную и хранится в families/{id}/secrets)
    match /families/{familyId}/secrets/{docId} {
      allow read: if false;   // приложение не читает через SDK, только через Cloud Function-free проверку
      allow write: if isMember(familyId);
    }
  }
}
```

> Почему так: `familyId` — это код-приглашение. Правила требуют, чтобы `uid` уже был
> в `memberUids`, поэтому угадать чужой код недостаточно для доступа к данным — только
> к возможности один раз добавить себя при присоединении (по вашему коду, который вы
> передали лично).

## 7. Офлайн и синхронизация

- **Firestore persistence**: `PersistentCacheSettings(100 МБ)` — все снапшоты доступны без сети.
- **Realtime-слушатели** (`callbackFlow`) живут в `ViewModel` и автоматически
  отписываются при уходе с экрана; кэш Firestore при этом продолжает работать.
- **Пуш-уведомления**: FCM только «будит» телефон; содержимое всё равно приходит из
  Firestore-кэша, поэтому уведомление не теряется при плохом интернете.
- **Мульти-девайс**: статус и заряд публикует только устройство с
  `isPrimaryForStatus = true` (или последнее активное). Пуши уходят на все токены
  партнёра — но не на свои собственные.

## 8. Что появится дальше архитектурно

| Фаза | Добавление |
|---|---|
| 1 | Room для задач/покупок (быстрые запросы, сортировка), `SyncWorker` |
| 2 | `CalendarSyncManager` (`CalendarContract`, `WRITE_CALENDAR`) |
| 5 | `ReceiptQrParser`, `ExpenseSplitCalculator` (чистые функции → тесты) |
| 6 | Glance-виджет, `PreferencesGlanceStateDefinition`, TileService, AccessibilityService |
| 7 | `PromoCodeParser` (RegEx + эвристики) с хэш-дедупликацией |
| 10 | `VoiceIntentParser` → Gemini Flash с локальным fallback |
