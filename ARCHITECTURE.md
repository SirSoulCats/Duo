# Duo — архитектура

## Слои

```
┌──────────────────────────────────────────────────────────────┐
│ presentation (Compose)                                       │
│  AppRoot · SessionViewModel · экраны · AppearanceViewModel    │
│  состояние: StateFlow<SessionState> / StateFlow<Appearance…>  │
└───────────────────────────┬──────────────────────────────────┘
                            │ domain-интерфейсы (без Android)
┌───────────────────────────▼──────────────────────────────────┐
│ domain                                                       │
│  модели: DuoUser, DuoFamily, FamilyMember, DeviceInfo,        │
│          AppearanceSettings, ThemeMode, PaletteId, AppIcon…   │
│  репозитории: AuthRepository, FamilyRepository, ThemeRepository│
└───────────────────────────┬──────────────────────────────────┘
                            │ реализации
┌───────────────────────────▼──────────────────────────────────┐
│ data                                                         │
│  AuthRepositoryImpl     → FirebaseAuth                        │
│  FamilyRepositoryImpl   → Firestore (snapshot listeners)      │
│  ThemeRepositoryImpl    → DataStore Preferences               │
│  FirestoreMappers       → ручная (де)сериализация Map ↔ model │
└──────────────────────────────────────────────────────────────┘
```

Правила, которых держится код:

- **Никакой рефлексии для Firestore.** Мапперы пишут/читают `Map<String, Any?>`. Схема совпадает
  с этим документом один в один, release-обфускация ничего не ломает.
- **Один источник правды о сессии** — `SessionViewModel`. Экраны не ходят в репозитории напрямую.
- **Тема — локальная.** `AppearanceSettings` живёт в DataStore; в Firestore её нет специально:
  у двух людей разные телефоны и разные вкусы.

## Движок тем

```
AppearanceSettings ──► DuoTheme()
  themeMode (LIGHT/DARK/SYSTEM/AMOLED)      ──► isDark
  nothingMode (bool)  ──► DuoColorSchemeFactory.nothing()   ← приоритет №1
  dynamicColor + SDK≥31 ──► dynamicDark/LightColorScheme()  ← приоритет №2
  paletteId / customSeed ──► DuoColorSchemeFactory.forSeed() ← приоритет №3
```

`DuoColorSchemeFactory` строит **все** тональные роли Material 3 из одного «семечка»
(HSL → тональная шкала): primary/onPrimary/…, surfaceContainer* (lowest…highest),
outline, error, inverse*. Нейтральные поверхности получают 8–12 % насыщенности оттенка
семечка — поэтому интерфейс тёплый, а не серый. AMOLED принудительно делает
`background`/`surface` чистым `#000000`.

Дополнительно тема отдаёт `DuoDimens` и `DuoTypography`:

| | Cozy Material 3 | Nothing OS |
|---|---|---|
| радиусы карточек | 22 dp | 6 dp |
| тени | 2 dp | нет, обводка 1 dp |
| заголовки | системный шрифт | моноширинный, uppercase, трекинг 2–4 sp |
| акцент | из палитры | `#FF0000` + красная точка-индикатор |

## Иконки приложения

`AndroidManifest.xml` объявляет `MainActivity` + **четыре** `activity-alias`
(`DuoIconLight`, `DuoIconDark`, `DuoIconNothing`, `DuoIconCozy`); активна ровно одна —
её выбирает `AppIconManager`.

```
AppearanceSettings.resolveIcon(isSystemDark)
  nothingMode                → NOTHING
  iconPreference == MANUAL   → manualIcon
  иначе                      → DARK / LIGHT по системной теме
```

`AppIconManager.apply()` сначала включает нужный alias, затем гасит остальные
(`PackageManager.DONT_KILL_APP`) — так иконка не «пропадает» из лаунчера даже на миг.
Каждая иконка — `<adaptive-icon>` с `<background>`, `<foreground>` и `<monochrome>`,
поэтому Android 13+ и Nothing Launcher умеют перекрашивать её под свою тему.

## Уютные фоны

`DuoScreenContainer(motif = …)` рисует градиент темы и полупрозрачный `VectorDrawable`
(400×400, белые контуры), тонируя его через `ColorFilter.tint(onSurface, alpha)`.
Пять узоров: `bg_home`, `bg_kitchen`, `bg_tasks`, `bg_finance`, `bg_duo`.

## Схема Firestore

```
users/{uid}
  familyId: string          // быстрый поиск семьи на новом устройстве
  updatedAt: number

families/{familyId}
  name: string
  inviteCode: string        // 6 символов, A-Z без похожих букв
  createdAt: number
  createdByUid: string

  members/{uid}
    uid: string
    displayName: string
    avatarColor: number      // ARGB
    activeStatusDeviceId: string?
    joinedAt: number
    devices: [               // массив, как ждёт мульти-девайс логика
      { deviceId, deviceName, fcmToken, isPrimaryForStatus,
        lastActiveAt, manufacturer, model, sdkInt, isNothingDevice }
    ]

  # --- коллекции будущих фаз (схема заложена заранее) ---
  statuses/{uid}            { statusText, emoji, etaMinutes, batteryLevel, sourceDeviceName, updatedAt }
  tasks/{taskId}            { title, assigneeUid, dueDate, repeatRule, priority, tags[], subtasks[], done, doneByUid, doneAt }
  shoppingItems/{itemId}    { name, quantity, unit, category, checked, checkedByUid, addedFromRecipeId }
  purchaseHistory/{itemId}  { name, category, lastBoughtAt, buyCount }
  pantry/{itemId}           { name, expiresAt, quantity }
  recipes/{recipeId}        { title, photoBase64Webp, ingredients[{name,qty,unit}], steps[], sourceUrl, portions }
  menuPlan/{dateId}         { date, recipeId, mealType }
  expenses/{expenseId}      { title, amount, paidByUid, splitRatio, category, date, receiptFnQrRaw }
  recurringPayments/{id}    { title, amount, dayOfMonth, category, active }
  meterReadings/{id}        { type, value, date }
  promocodes/{promoHashId}  { shop, code, discount, expiresAt, used, sourcePackage }
  parcels/{parcelId}        { shop, qrImageBase64Webp, barcodeValue, pickupCodeDigits, pickupAddress, comment, storageDeadline, status }
  wiki/{articleId}          { title, category, content, updatedAt }
  medicine/{itemId}         { name, expiresAt, quantity, purpose }
  maintenance/{itemId}      { title, intervalDays, lastDoneAt, nextDueAt }
  importantDates/{dateId}   { title, date, remindDaysBefore, repeatYearly }
  links/{linkId}            { url, category, title, previewImageUrl }
```

Почему `users/{uid}` появился сверх исходной схемы: без него новое устройство не может
узнать, в какой семье состоит человек (перебор всех `families/*` невозможен).

### Мульти-девайс

- Каждый телефон при старте делает upsert своего `DeviceInfo` в `devices[]` (транзакция).
- Ровно один девайс помечен `isPrimaryForStatus`; его же `deviceId` дублируется в
  `activeStatusDeviceId`. С него уходят статус «Еду домой» и заряд батареи.
- Пуши (Фаза 6) уходят на `fcmToken` всех устройств партнёра, а не только на основной.

## Правила безопасности

Полный файл — [../firestore.rules](../firestore.rules). Ключевые идеи:

- `users/{uid}` — только владелец.
- `families/{familyId}` — читать может любой авторизованный (нужно для входа по коду),
  менять — только участник.
- `families/{familyId}/members/{uid}` — себя правит каждый, партнёра видно (статусы),
  писать партнёру тоже можно (обновление устройства/статуса).
- Всё остальное под `families/{familyId}/**` — только участникам семьи.
- Удаление документов запрещено: история семьи не должна исчезать случайно.

Деплой правил: `firebase deploy --only firestore:rules` (или вставить в консоль Firebase).

## Offline-first

Firestore включается с постоянным кэшем (по умолчанию), поэтому чтение и запись работают
без сети, а изменения доезжают при появлении интернета. DataStore хранит настройки темы
локально и мгновенно отдаёт их на старте — приложение не мигает белым экраном.
