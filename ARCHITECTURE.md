# ARCHITECTURE — Duo

## 1. Принципы

- **Offline-first.** Firestore с persistent cache (100 МБ): всё читается/пишется локально, синхронизация — при появлении сети.
- **0 ₽.** Только бесплатный Spark-план Firebase: без Storage (картинки — WebP Base64 в документах), без Cloud Functions (пуши — прямые FCM HTTP v1 запросы с устройства, Фаза 6).
- **Два пользователя.** Безопасность строится на том, что в проекте Firebase ровно два аккаунта; после регистрации обоих рекомендуется выключить создание новых пользователей в Firebase Console (Authentication → Settings → User actions).
- **MVVM + Clean Architecture (лёгкая).** `ui` → `ViewModel` → `domain/repository` (интерфейсы) → `data` (Firestore/DataStore). DI — Hilt.

## 2. Слои и пакеты

```
app.duo.home
├── DuoApp.kt                 — @HiltAndroidApp, WorkManager Configuration.Provider, каналы, первый запуск
├── MainActivity.kt           — FragmentActivity (BiometricPrompt): Splash, edge-to-edge, deep link duo://join, синхронизация иконки, кнопки громкости → VolumeKeys
├── MainViewModel.kt          — «ворота» (AUTH → PROFILE_SETUP → PAIRING → HOME), диалог нового устройства, праздник
├── core/
│   ├── theme/                — AppearanceSettings, CozyPalette, SchemeGenerator (seed → M3 ColorScheme), DuoTheme
│   ├── designsystem/         — DuoScreenContainer, CozyBackground, DotMatrixText, DuoCard, состояния, аватарки, ColorPicker,
│   │                           DuoBase64Image + Base64BitmapCache (LruCache 32 МБ, декодирование только на Dispatchers.IO — 0.8.2)
│   ├── input/VolumeKeys      — перехват клавиш громкости для «Режима готовки без рук» (0.8.2)
│   ├── icon/AppIconManager   — activity-alias переключение 4 иконок
│   ├── haptics/DuoHaptics    — tap / success / nothingPulse / heartbeat
│   ├── security/             — CredentialVault: «запомнить логин и пароль» (AES-GCM, ключ в Android Keystore);
│   │                           FamilyCrypto: сквозное шифрование полей семьи (AES-256-GCM, PBKDF2 от familyId + соль семьи, формат ENCv1) — документы и секретные статьи вики;
│   │                           DuoBiometrics (BiometricPrompt), SecureWindow (FLAG_SECURE), KeepScreenOn (0.8.2)
│   └── util/                 — ImageCompressor (WebP), InviteCodes, QrCodeGenerator, Dates, SmartClipboard, DevResetGuard, CrashReporter
├── data/
│   ├── model/                — все модели Firestore (см. §3)
│   ├── firestore/            — имена коллекций
│   ├── preferences/          — DataStore: AppearancePreferences, LocalStatePreferences (deviceId, флаги), NotificationPreferences (тихие часы, батарея, статусы, аппаратная кнопка)
│   ├── repository/           — AuthRepositoryImpl, UserRepositoryImpl (+ DeviceDedup), FamilyRepositoryImpl, DashboardRepositoryImpl
│   └── maintenance/          — FamilyDataSanitizer (0.8.2.1): чистка следов тестовой половинки/демо-сидера и починка осиротевших ссылок; DeviceDedup (склейка дублей смартфонов) — в repository/
├── domain/repository/        — интерфейсы репозиториев
├── domain/usecase/           — TaskCompleter (закрытие задачи: повтор + ротация + хаптика + календарь), StatusUpdater (статус + батарея + ETA-push), AutoMenuPlanner, FinanceMath (сводка месяца «кто сколько платил», статусы платежей и напоминания 5/3/2/1/0 дней, расход по счётчикам)
├── notifications/            — каналы (+ `duo_quiet` для тихих часов), DuoNotifier (Cozy / Nothing стиль, переадресация в тихий канал), DuoMessagingService (FCM-приёмник → NotificationSync.showOnce),
│                               FcmDirectSender (FCM HTTP v1 прямо с телефона: JWT RS256 по ключу сервисного аккаунта из assets, кэш токена), PartnerPush (push партнёру по токенам его устройств с общим ключом дедупликации)
├── sync/                     — DeviceHeartbeatWorker (HiltWorker, каждые 6 ч); NotificationSync (единые правила показа + дедупликация по ключам, отметка только после успешного показа; ключи/тексты общие для Firestore-слушателей и FCM);
│                               PokeWatcher / NudgeWatcher / PaymentReminderWatcher / StatusWatcher (snapshot-слушатели в scope процесса, стартуют из DuoApp); BatterySync (заряд партнёру при Δ≥3 %, «телефон садится» раз в день);
│                               NotificationPollWorker (каждые 15 мин: «тыки», «подпихи», платежи, даты и ТО дома, статусы, батарея, обновление виджета — страховка, когда прямой push недоступен)
├── quick/                    — QuickAction (status / add / capture), QuickActionActivity (окно поверх любого приложения), DuoTiles (3 плитки шторки), DuoHardwareKeyService (AccessibilityService: физическая клавиша → быстрое действие, режим обучения)
├── widget/                   — DuoWidget 2.0 (Glance, вкладки Сегодня · Дом/Покупки/Рецепты · Задачи · Сводка, 4 скина + прозрачность, мгновенный локальный ответ, deeplinks duo://widget_nav/*, keyguard), WidgetNav/WidgetSkins/WidgetPreferences/WidgetThumbs, DuoWidgetData (Hilt EntryPoint), DuoWidgetReceiver, DuoWidgetConfigActivity
└── ui/
    ├── navigation/DuoRoot    — AnimatedContent по воротам + NavHost-ы (type-safe routes)
    ├── auth/  profile/  pairing/  settings/  dev/
    ├── home/                 — HomeShell (нижняя навигация: Главная · Задачи · Дом · Финансы · Ещё; deep link `kitchen` → Дом/Закупки) + DashboardScreen/ViewModel (Фаза 1)
    ├── tasks/                — TasksScreen (Список | Календарь-сетка месяца, 0.8.1) / TasksViewModel / TaskEditorSheet / TaskTemplatesSheet (Фаза 2); domain/usecase/TaskCompleter (готово/повтор/ротация/подзадачи) + TaskCalendarSync (событие в календаре: создать/обновить/удалить/«✅»)
    ├── house/                — HouseScreen: Bento-хаб 2×6 (12 плиток `HouseSection`, бейджи из HouseHubViewModel) + экраны разделов с шапкой «← Дом» и чипами (0.8.1);
                                HouseViewModel / HouseSheets: вики · ТО дома · радар дат (Фаза 9); DocumentsScreen / DocumentsViewModel: документы (камера через FileProvider, галерея, WebP ≤ 1024 px, zoom-просмотрщик, share);
                                разделы «Питомцы» и «Посылки и Промо» — поверх HouseHubViewModel; данные — HouseRepository (wiki / maintenance / importantDates), DocumentsRepository (documents)
    ├── kitchen/              — KitchenSection (вызывается из «Дома»: Закупки + «В магазине» + Запасы 🍎🧼💊 по StockKind + Рецепты + Меню), KitchenViewModel (поиск каталога на Default + debounce, степпер, пакетные удаления), KitchenSheets (Фаза 3, 0.8.0, 0.8.1),
                                RecipesViewModel, RecipesScreen (список/меню/«Готовим»), RecipeSheets (карточка/редактор/импорт/выбор в меню) (Фаза 4),
                                CatalogAndAutoMenuSheets (каталог рецептов, автоменю; данные — data/model/RecipeCatalog(+Data), логика — domain/usecase/AutoMenuPlanner) (0.5.1)
    └── finance/              — FinanceScreen (Расходы · Платежи · Счётчики; бейдж «кто платил» = аватар + имя), FinanceViewModel, FinanceSheets (трата со сканером чека ФНС, регулярный платёж, показание, тарифы);
                                модели — data/model/FinanceModels (ExpenseCategories, MeterType, FnsReceipt), чистая математика — domain/usecase/FinanceMath (Фаза 5)
```

### Поток «ворот»

`MainViewModel.uiState.gate` вычисляется из данных, а не навигацией:

| Условие | Gate |
|---|---|
| `auth.uid == null` | `AUTH` |
| устройство ещё не зарегистрировано для uid | `LOADING` |
| `users/{uid}` нет или `displayName` пуст | `PROFILE_SETUP` |
| `familyId` пуст | `PAIRING` |
| иначе | `HOME` |

Поэтому после сохранения профиля или вступления в семью экран меняется сам, на всех устройствах одинаково.

### Dual Theme Engine

`AppearanceSettings` (DataStore) → `DuoTheme(settings)`:

- `nothingMode = true` → `SchemeGenerator.nothing(dark)` (чёрный/белый + `#FF0000`), `NothingTypography` (моноширинные подписи, заголовки через `DotMatrixText`), `NothingShapes` (радиусы 4–14 dp).
- иначе `dynamicColor && SDK ≥ 31` → Material You; иначе `SchemeGenerator.fromSeed(seed, dark, amoled, mono)` — тональные палитры (HSL-тона 0–100) → роли M3.
- `DuoStyle` (CompositionLocal) отдаёт `nothingMode`, `isDark`, `backgroundAlpha` (в тёмной теме ×0.75), `accent`, радиусы карточек.

### AppIconManager

Манифест содержит 4 `activity-alias` → `MainActivity`; LAUNCHER-фильтр только у них. `apply(icon)` сначала включает новый alias, затем выключает остальные (`DONT_KILL_APP`). Авто-режим: `nothingMode → NOTHING`, тёмная → `DARK`, иначе `LIGHT`. Каждая иконка имеет `<monochrome>` для системных тематических иконок Android 13+ и Nothing Icon Pack.

### Мульти-девайс

- `deviceId` — `ANDROID_ID` (или UUID), хранится в DataStore `device_identity` (исключён из бэкапа).
- При каждом старте/heartbeat `registerCurrentDevice()` обновляет `devices[]` в `users/{uid}` и зеркале `members/{uid}`; первый девайс автоматически `isPrimaryForStatus`.
- Вход с нового телефона при уже заполненном профиле → `DeviceRegistration.isNewDevice = true` → диалог «сделать основным?» (показывается один раз на пару uid+deviceId).
- Фоновые статусы (заряд, ETA — Фаза 6) отправляет только устройство с `deviceId == activeStatusDeviceId`.

## 3. Схема данных Firestore

```
users/{uid}                                   — источник правды профиля (нужен ДО появления семьи)
  displayName, affectionateTitle, avatarBase64Webp, avatarColorHex, birthDate (yyyy-MM-dd),
  activeStatusDeviceId, devices[{deviceId, name, fcmToken, isPrimaryForStatus, lastActiveAt}],
  familyId, email, createdAt, updatedAt

families/{familyId}
  familyName, relationshipStartDate (yyyy-MM-dd), inviteCode (4 цифры), createdAt, createdByUid,
  memberUids[], memberCount
  members/{userId}      — зеркало профиля + customNicknameByPartner (пишет партнёр)
  statuses/{userId}     — statusText, emoji, etaMinutes, etaArriveAt, batteryLevel, charging, batteryUpdatedAt, lowBatteryAt, sourceDeviceName, updatedAt
  statuses/coupleDoodle — ✏️ «живая записка» (0.8.2): imageBase64Webp (WebP 400×250), caption, authorUid, createdAt, nothingStyle
  tasks/{taskId}        — title, notes, assigneeUid ("" = вместе), dueDate (локальная полночь, ms), dueTime "HH:mm", repeatRule none|daily|weekly|monthly,
                          rotate («чья очередь»), priority 0..3, tags[], subtasks[{title, done}], done, doneByUid, doneAt, nudgedAt, nudgedByUid, calendarEventId + calendarOwnerUid (событие в календаре телефона владельца), createdByUid, createdAt, updatedAt
  taskTemplates/{id}    — title, notes, defaultAssigneeUid?, repeatRule, rotate, priority, tags[], subtasks[], createdByUid, createdAt, useCount
  pokes/{pokeId}        — fromUid, toUid, emoji, text, kind attention|love|urgent, createdAt («тыкнуть» партнёра)
  shoppingItems/{itemId}— name, quantity, unit, category(отдел из ShoppingCatalog), checked, checkedByUid, checkedAt, addedByUid, note, addedFromRecipeId
  purchaseHistory/{key} — name, category, lastBoughtAt, buyCount (key = нормализованное название)
  pantry/{itemId}       — 🧊 продукты: name, quantity, unit, category, expiresAt (локальная полночь), note, addedByUid (StockKind.FOOD)
  household/{itemId}    — 🧴 бытовая химия: та же PantryItem без срока (StockKind.HOUSEHOLD)
  medicine/{itemId}     — 💊 аптечка: PantryItem + purpose («от чего»), expiresAt (StockKind.MEDS)
  recipes/{recipeId}    — title, description, photoBase64Webp | photoUrl (http… или file:///android_asset/recipes/<id>.webp для каталога), ingredients[{name, qty, unit, note}], steps[], sourceUrl (duo://catalog/<id> для встроенного каталога), portions, totalMinutes, tags[], favorite, timesCooked, lastCookedAt
  menuPlan/{dateId}     — dateId = yyyy-MM-dd_mealType; date, mealType, recipeId | title (свободный текст), note, portions (0 = как в рецепте), leftoverOf (дата готовки, если это разогрев), setByUid
  expenses/{expenseId}  — title, amount, paidByUid, category, date, receiptFnQrRaw, note, recurringId + period (если из регулярного платежа), createdByUid; историческое: splitRatio и kind=settle (деление/переводы убраны в 0.6.2, записи-переводы скрыты)
  recurringPayments/{id}— title, amount (0 = разная), dayOfMonth, category, active, lastPaidPeriod (yyyy-MM), lastPaidAt, lastPaidByUid, note (splitRatio — историческое)
  meterReadings/{id}    — type (cold/hot/electric/electric_night/gas/heat — MeterType.id), value, date, enteredByUid
  financeSettings/main  — tariffs{typeId: ₽ за единицу}, meters[typeId] (какие счётчики есть), monthlyBudget
  promocodes/{hashId}   — shop, code, discount, expiresAt, used, sourcePackage   (id = sha1(shop+code))
  parcels/{parcelId}    — shop, qrImageBase64Webp, barcodeValue, pickupCodeDigits, pickupAddress, comment, storageDeadline, status
  wiki/{articleId}      — title, category (О нас/Размеры/Дом/Документы/Питомцы/Здоровье/Разное), content, updatedAt, updatedByUid, createdAt
  maintenance/{itemId}  — title, intervalDays, lastDoneAt, nextDueAt, note, createdByUid
  importantDates/{id}   — title, date (ISO), kind birthday|anniversary|countdown|other, remindDaysBefore, repeatYearly, note, createdByUid
  documents/{docId}     — title, category (Личные/Квартира/Авто/Медицина/Гарантии и чеки), ownerUid ("" = общий), documentNumber*, issueDate, expiryDate (ISO), notes*, pagesBase64Webp[]* (≤ 6 страниц WebP ≤ 1024 px q80), createdByUid, createdAt, updatedAt
                          * — в облаке лежит шифртекст `ENCv1:…` (FamilyCrypto); wiki/{id}.content тоже, если `secret == true`
  links/{linkId}        — url, category(рецепт/свидание/покупка/мем), title, previewImageUrl
```

Все Kotlin-модели — в `data/model/` с значениями по умолчанию (требование Firestore). Даты-календарь — ISO-строки, моменты времени — `Long` (epoch millis).

### Почему есть `users/{uid}` поверх `families/.../members`

Профиль создаётся на шаге 2 онбординга, когда семьи ещё нет. `users/{uid}` — источник правды и «указатель» на `familyId` для входа с нового устройства. `members/{uid}` — зеркало для партнёра; единственное поле, которое пишет партнёр, — `customNicknameByPartner`, поэтому зеркалирование не затирает его (используется `set(merge)` с явным набором полей).

### Изображения без Firebase Storage

`ImageCompressor`: аватарки — 256×256 WebP q75 (~10–20 КБ), контент — до 800 px (~15–45 КБ), Base64 в поле документа. Лимит документа 1 МБ — с запасом.

## 4. Firestore Security Rules

Актуальная версия — в [`firestore.rules`](firestore.rules). Суть:

- `users/{uid}`: читать — любой вошедший (для карточки авто-обнаружения), писать — только владелец.
- `families/{id}`: читать — любой вошедший; создать — только с собой единственным участником; обновлять — участник, либо посторонний при строгом «присоединении вторым» (`memberCount 1→2`, `memberUids + [me]`, `inviteCode` не меняется).
- `members/{uid}`: создать — только себя; обновлять — любой участник семьи (прозвище партнёра).
- Остальные подколлекции — только участники семьи.

## 5. Сборка и выпуск

- `debug`: `applicationIdSuffix = ".debug"`, имя «Duo Debug» — ставится рядом с релизом.
- `release`: R8 + shrinkResources, подпись из `KEYSTORE_PATH/KEYSTORE_PASSWORD/KEY_ALIAS/KEY_PASSWORD` (env) или `keystore.properties`; без ключа — debug-подпись для локальных проверок.
- CI: `android-ci.yml` на каждый push (без секрета Firebase используется заглушка `ci/google-services.placeholder.json`), `release.yml` на тег `v*` → GitHub Release с APK и заметками из `CHANGELOG.md`.

## 6. Уведомления и Nothing Phone (3a) Pro

- Каналы созданы в `DuoApp.onCreate`: `duo_general`, `duo_eta_home`, `duo_nudge_urgent`, `duo_parcel_ready`, `duo_timers` — в Nothing OS к каждому привязывается свой Glyph-паттерн.
- `DuoNotifier`: в Nothing-режиме — `DecoratedCustomViewStyle` с моноширинным заголовком капсом, красной точкой и коротким вибро `0-30-40-30`; в Cozy — `BigTextStyle`.
- FCM: `DuoMessagingService` показывает data-сообщения (`key`, `channel`, `title`, `body`, `notificationId`, `deepLink`) через `NotificationSync.showOnce` и обновляет токен устройства.
- **Push без сервера (0 ₽).** `FcmDirectSender` отправляет FCM HTTP v1 прямо с телефона: ключ сервисного аккаунта лежит в `assets/fcm_service_account.json` (в git не попадает, CI пишет из секрета `FCM_SERVICE_ACCOUNT_JSON`), access-token получается по JWT RS256 и кэшируется. `PartnerPush` шлёт на все `devices[].fcmToken` партнёра. Источник правды — Firestore; push только будит телефон. Если ключа нет — всё доходит фоновой проверкой (≤ 15 мин).
- **Дедупликация.** Одно событие = один ключ (`poke:{id}`, `nudge:{taskId}:{nudgedAt}`, `eta:{uid}:{updatedAt}`, `lowbat:{uid}:{lowBatteryAt}`, `status:{uid}:{updatedAt}`, `payment:{id}:{period}:{days}`); его вычисляют одинаково отправитель (для push) и получатель (из Firestore), а `NotificationSync.showOnce` показывает первый пришедший и игнорирует остальные.
- **Тихие часы** (`NotificationPreferences`, по умолчанию 23:00–08:00): `DuoNotifier` переводит обычные уведомления в канал `duo_quiet` (IMPORTANCE_LOW); `duo_nudge_urgent` пробивается, если включено «Срочное пробивается»; `duo_shopping_live` и `duo_timers` не приглушаются.
- **Статусы заботы.** `StatusUpdater` пишет статус + заряд (если «Делиться зарядом»), для «Еду домой» сохраняет `etaArriveAt`; получатель считает `etaLeftMinutes` локально (нет лишних записей). `BatterySync` делится зарядом при изменении ≥ 3 % и один раз в день шлёт «телефон садится» (≤ 15 %, не на зарядке).
- **Вне приложения.** `QuickActionActivity` (тема `Theme.Duo.Quick`, прозрачная) — одно окно для плиток, виджета и аппаратной кнопки; `DuoHardwareKeyService` — AccessibilityService только с `flagRequestFilterKeyEvents` (без чтения экрана), режим обучения сохраняет `keyCode` в DataStore. Виджет — Glance с `PreferencesGlanceStateDefinition` (вкладка на экземпляр), данные через `@EntryPoint`, обновление при уходе из приложения и из `NotificationPollWorker`.
