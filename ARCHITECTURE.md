# ARCHITECTURE — Duo

## 1. Общие принципы

* **MVVM + Clean Architecture** в одном Gradle-модуле `:app`: слои разделены
  пакетами `presentation / domain / data`. При росте проекта пакеты выносятся
  в отдельные модули без изменения контрактов (`domain` — чистый Kotlin).
* **Однонаправленный поток данных**: `ViewModel` публикует `StateFlow<ScreenUiState<T>>`,
  экран только отображает состояние и отправляет события.
* **Offline-first**: Firestore с дисковым кэшем, чтение через snapshot-листенеры,
  записи сначала попадают в локальную очередь и синхронизируются при появлении сети.
* **Приватность**: один документ `families/{familyId}`, ровно два UID в `memberUids`,
  правила Firestore/Storage запрещают всё остальное. Резервное копирование отключено.
* **UI**: только русский язык, Compose + Material 3, тёмная тема по умолчанию,
  монохром + `#FF0000`, акцентные подписи — `FontFamily.Monospace` с разрядкой.

## 2. Диаграмма слоёв

```mermaid
flowchart TB
    subgraph P["presentation (Compose)"]
        Screens["Splash / Вход / Разделы / Ещё / Настройки"]
        VM["ViewModel + StateFlow&lt;ScreenUiState&gt;"]
        Nav["Navigation Compose + BottomBar"]
        Theme["DuoTheme (Material 3)"]
        Screens --> VM
        Nav --> Screens
        Theme --> Screens
    end
    subgraph D["domain (чистый Kotlin)"]
        Models["Family, FamilyMember, AuthState, DuoException"]
        Repos["интерфейсы репозиториев"]
        UC["Use case: валидация, членство, старт, семья"]
        UC --> Repos
        UC --> Models
    end
    subgraph DATA["data"]
        Impl["AuthRepositoryImpl / FamilyRepositoryImpl / FcmTokenRepositoryImpl"]
        Firebase["FirebaseAuth · Firestore (persistent cache) · FCM · Storage"]
        Local["DataStore Preferences"]
        Work["WorkManager + HiltWorker"]
        Impl --> Firebase
        Impl --> Local
        Impl --> Work
    end
    subgraph DI["di (Hilt SingletonComponent)"]
        Modules["FirebaseModule · RepositoryModule"]
    end
    VM --> UC
    VM --> Repos
    Impl -. @Binds .-> Repos
    Modules --> Impl
    Modules --> Firebase
```

`domain` не знает ни об Android, ни о Firebase: все ошибки маппятся в
`DuoException(DuoErrorKind)`, а `FamilySource` абстрагирует `Source.CACHE/SERVER`.

## 3. Пакеты модуля `:app`

| Пакет | Ответственность |
| --- | --- |
| `DuoApplication`, `MainActivity` | Hilt-граф, `Configuration.Provider` для WorkManager, запуск Compose |
| `di` | `FirebaseModule` (Auth/Firestore/FCM/Storage/familyId), `RepositoryModule` (`@Binds`) |
| `data.local` | `SessionPreferences` (DataStore): последний e-mail |
| `data.remote.firebase` | маппинг `DocumentSnapshot` и ошибок Firebase в доменные типы |
| `data.remote.fcm` | `DuoFirebaseMessagingService`: сохранение нового токена |
| `data.repository` | реализации репозиториев, офлайн-чтение, проверка членства |
| `data.work` | `FcmTokenSyncWorker`, `FamilySyncScheduler` |
| `domain.model` | `Family`, `FamilyMember`, `AuthState`, `DuoErrorKind`, `FamilySource` |
| `domain.repository` | контракты `AuthRepository`, `FamilyRepository`, `FcmTokenRepository` |
| `domain.usecase` | `CredentialsValidator`, `FamilyMembershipVerifier`, `Observe/RefreshFamily`, `ResolveStartDestination` |
| `presentation.core` | `ScreenUiState`, `ScreenStateContainer`, `DuoSection`, `DuoTopBar`, сообщения об ошибках |
| `presentation.theme` | палитра, типографика, `DuoTheme` |
| `presentation.navigation` | `DuoRoute`, `DuoNavHost`, `DuoBottomBar` |
| `presentation.*` | экраны и их `ViewModel` (splash / login / section / more / settings) |

## 4. Навигация

```text
splash ──(сессия + семья подтверждены)──► today
   └──(нет сессии / семья не подтверждена)──► login ──► today

today ─ tasks ─ shopping ─ recipes ─ more   (BottomBar, 5 вкладок)
more ─► section/{sectionId}   (Финансы, Статусы, Промокоды, Посылки,
                               Вики, Аптечка, ТО, Даты, Ссылки)
more ─► settings ─► login (после выхода)
```

BottomBar скрывается на `splash`, `login`, `section/*` и `settings`.
Каждый экран данных использует `ScreenStateContainer` с четырьмя ветками:
`Loading`, `Empty` (дружелюбная заглушка раздела), `Error` (текст + «Повторить»),
`Content`. На Splash и экране входа Loading/Error встроены в форму, а Empty —
подсказка «Сохранённого аккаунта пока нет».

## 5. Вход и привязка к семье

```mermaid
sequenceDiagram
    participant U as Пользователь
    participant VM as Login/Splash VM
    participant A as AuthRepositoryImpl
    participant F as Firebase Auth
    participant FS as Firestore (cache + server)
    U->>VM: e-mail + пароль
    VM->>A: signIn(...)
    A->>F: signInWithEmailAndPassword().await()
    F-->>A: FirebaseUser(uid)
    A->>FS: families/{familyId}.get(SERVER)
    FS-->>A: { name, memberUids[2] }
    A->>A: FamilyMembershipVerifier.verify(family, uid)
    A->>FS: members/{uid} — создать при первом входе
    A->>A: SessionPreferences.saveLastEmail()
    A-->>VM: Result<FamilyMember>
    VM->>U: переход на «Сегодня»
```

* `familyId` попадает в `BuildConfig.FAMILY_ID` из `local.properties`
  (`DUO_FAMILY_ID`), `-PDUO_FAMILY_ID` или env; по умолчанию `duo-family`.
* Если сервер недоступен при входе, проверяется кэш; при холодном старте
  `restoreSession()` читает только кэш. Нет кэша и нет сети → экран ошибки
  с «Повторить» и «Выйти из аккаунта».
* Аккаунт, которого нет в `memberUids`, немедленно разлогинивается.
* Сам документ семьи клиент **не может изменить** (`allow write: if false`),
  поэтому «ровно двое» задаётся администратором проекта.

## 6. Схема данных Firestore

```text
families/{familyId}/                       # документ: name, memberUids[2], maxMembers: 2
  members/{userId}          — displayName, avatarColor, fcmToken, uid, updatedAt
  statuses/{userId}         — statusText, emoji, etaMinutes, batteryLevel, updatedAt
  tasks/{taskId}            — title, assigneeUid, dueDate, repeatRule, priority,
                              tags[], subtasks[], done, doneByUid, doneAt
  shoppingItems/{itemId}    — name, quantity, unit, category(отдел), checked,
                              checkedByUid, addedFromRecipeId
  purchaseHistory/{itemId}  — name, category, lastBoughtAt, buyCount
  pantry/{itemId}           — name, expiresAt, quantity
  recipes/{recipeId}        — title, photoUrl, ingredients[{name, qty, unit}],
                              steps[], sourceUrl, portions
  menuPlan/{dateId}         — date, recipeId, mealType
  expenses/{expenseId}      — title, amount, paidByUid, splitRatio, category, date
  recurringPayments/{paymentId} — title, amount, dayOfMonth, category, active
  meterReadings/{readingId} — type(вода_гор/вода_хол/электро), value, date
  promocodes/{promoId}      — shop, code, discount, expiresAt, used, sourcePackage
  parcels/{parcelId}        — shop, qrImageUrl, pickupAddress, comment,
                              storageDeadline, status(ожидается/забрать/забрано)
  wiki/{articleId}          — title, category, content, updatedAt
  medicine/{itemId}         — name, expiresAt, quantity, purpose
  maintenance/{itemId}      — title, intervalDays, lastDoneAt, nextDueAt
  importantDates/{dateId}   — title, date, remindDaysBefore, repeatYearly
  links/{linkId}            — url, category(рецепт/свидание/покупка/мем),
                              title, previewImageUrl
```

Даты — `Timestamp`, деньги — `number`, ссылки на сущности — `string` с id
документа. Вложенные массивы (`ingredients`, `tags`, `subtasks`) хранятся
в документе, а не подколлекциями: объём данных семьи небольшой, а офлайн-кэш
тогда отдаёт весь объект целиком.

## 7. Security Rules (готовые к публикации)

Идентичны файлу [`firestore.rules`](firestore.rules):

```javascript
rules_version = '2';

service cloud.firestore {
  match /databases/{database}/documents {

    function isSignedIn() {
      return request.auth != null;
    }

    function familyData(familyId) {
      return get(/databases/$(database)/documents/families/$(familyId)).data;
    }

    function isFamilyMember(familyId) {
      return isSignedIn()
        && familyData(familyId).memberUids is list
        && familyData(familyId).memberUids.size() == 2
        && request.auth.uid in familyData(familyId).memberUids;
    }

    match /families/{familyId} {
      allow read: if isSignedIn()
                  && resource.data.memberUids is list
                  && request.auth.uid in resource.data.memberUids;
      allow write: if false;

      match /members/{userId} {
        allow read: if isFamilyMember(familyId);
        allow create: if isFamilyMember(familyId)
                      && request.auth.uid == userId
                      && request.resource.data.uid == userId;
        allow update: if isFamilyMember(familyId)
                      && request.auth.uid == userId
                      && request.resource.data.uid == resource.data.uid;
        allow delete: if false;
      }

      match /statuses/{userId} {
        allow read: if isFamilyMember(familyId);
        allow create, update: if isFamilyMember(familyId) && request.auth.uid == userId;
        allow delete: if false;
      }

      match /{collection}/{documentId} {
        allow read, write: if isFamilyMember(familyId)
                           && collection != 'members'
                           && collection != 'statuses';
      }
    }
  }
}
```

Правила Storage ([`storage.rules`](storage.rules)) — та же проверка через
`firestore.get()` для пути `families/{familyId}/...`:

```javascript
rules_version = '2';
service firebase.storage {
  match /b/{bucket}/o {
    function isFamilyMember(familyId) {
      return request.auth != null
        && request.auth.uid in firestore.get(/databases/(default)/documents/families/$(familyId)).data.memberUids;
    }
    match /families/{familyId}/{allPaths=**} {
      allow read, write: if isFamilyMember(familyId);
    }
  }
}
```

## 8. Offline-first, фоновые задачи, DI

* `FirebaseModule` явно включает `PersistentCacheSettings` (на Android дисковый
  кэш по умолчанию, 100 МБ); snapshot-листенеры отдают кэш сразу, затем сервер.
* `FamilyRepository.loadFamily(Source.CACHE/SERVER/DEFAULT)` используется для
  восстановления сессии, `observeFamily()` — для состояний экранов.
* `FcmTokenSyncWorker` (`@HiltWorker` + `@AssistedInject`) раз в сутки при наличии
  сети обновляет `members/{uid}.fcmToken`; при сетевой ошибке — `Result.retry()`.
  `DuoApplication` реализует `Configuration.Provider` с `HiltWorkerFactory`,
  стандартный `WorkManagerInitializer` удалён из манифеста.
* `DuoFirebaseMessagingService` обрабатывает `onNewToken` и пишет токен в Firestore.
* `SessionPreferences` (DataStore Preferences) хранит последний e-mail; файл
  настроек устойчив к `IOException`.

## 9. Что подключено сейчас и что появится позже

| Библиотека | Фаза 0 | Следующие фазы |
| --- | --- | --- |
| Hilt + KSP, Coroutines/Flow, Navigation Compose, Material 3, DataStore | ✅ | — |
| `material-icons-extended` 1.7.8 (заморожена, M3 1.5+ не тянет иконки транзитивно) | ✅ | замена на локальные vector drawable при полировке |
| Firebase Auth / Firestore / FCM / Storage | ✅ (Auth, Firestore, FCM-токены, провайдер Storage) | загрузка фото, пуши |
| WorkManager | ✅ (синхронизация токена) | напоминания о платежах, сроках, ПВЗ |
| Glance | каталог | виджеты (Фаза 6) |
| Coil | каталог | фото рецептов/превью (Фазы 4, 10) |
| Jsoup + `schema.org/Recipe` | каталог | импорт рецептов (Фаза 4, + desugaring NIO) |
| ML Kit Barcode | каталог | QR посылок (Фаза 8) |
| CalendarContract, NotificationListenerService, SpeechRecognizer | платформенные API | Фазы 2, 7, 10 |
| Gemini Flash API | не вызывается | голосовой ввод, ключ только из Remote Config / защищённого документа (Фаза 10) |

## 10. Тестирование

`./gradlew testDebugUnitTest` запускает JVM-тесты без эмулятора:
валидация формы входа, проверка «ровно два участника», выбор стартового экрана,
каталог разделов. В Фазе 11 добавятся тесты ключевой логики расчётов и экспорта.
