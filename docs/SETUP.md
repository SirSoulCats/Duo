# SETUP — первичная настройка Duo

Инструкция рассчитана на двух пользователей (вас и вашу девушку) и приватный
GitHub-репозиторий. Выполняется один раз. **Никогда не коммитьте**
`google-services.json`, keystore и пароли — они уже в `.gitignore`.

---

## 1. Инструменты

* Android Studio (актуальная стабильная) с **JDK 21**.
* Android SDK Platform **Android 17 / API 37.1** и Build Tools 36.0.0+:
  `SDK Manager → SDK Platforms → Android 17 (API 37.1)`.
* [Firebase CLI](https://firebase.google.com/docs/cli) (`npm i -g firebase-tools`)
  — нужна только для публикации правил; всё можно сделать и через консоль.
* `adb` для установки APK.

## 2. Проект Firebase

1. Откройте [Firebase Console](https://console.firebase.google.com/) →
   **Создать проект**. Отключите Google Analytics (приложению она не нужна).
2. **Project settings → Your apps → Android**:
   * Package name: `com.sirsoulcats.duo`;
   * App nickname: `Duo`;
   * Debug signing certificate SHA-1 — необязательно для e-mail/пароля;
   * скачайте `google-services.json`.
3. Положите файл в `app/google-services.json` (именно в модуль `app`).
   Для CI используется заглушка `app/google-services.json.example`, она
   **не подключается к реальному проекту**.

## 3. Authentication: ровно два пользователя

1. **Build → Authentication → Sign-in method** → включите **Email/Password**
   (вторую опцию «Email link» можно оставить выключенной).
2. **Users → Add user** — создайте два аккаунта, например
   `duo-one@example.com` и `duo-two@example.com` с надёжными паролями.
3. Скопируйте **User UID** обоих пользователей — они понадобятся в п. 5.
4. Рекомендуется включить защиту от перебора e-mail
   (**Authentication → Settings → Email enumeration protection**).

## 4. Cloud Firestore, FCM, Storage

1. **Build → Firestore Database → Create database** → режим **Production**,
   регион поближе к вам. На вопрос о правилах выберите «закрыть доступ» —
   мы зальём свои правила ниже.
2. **Build → Cloud Messaging**: Firebase Cloud Messaging включается автоматически
   при регистрации Android-приложения; убедитесь, что в настройках проекта
   указан тот же `google-services.json`. Для пушей в следующих фазах понадобится
   Server key / сервисный аккаунт — он остаётся вне репозитория.
3. **Build → Storage → Get started** → создайте bucket. Storage требует тариф
   Blaze (есть бесплатная квота). Файлы приложение будет складывать по пути
   `families/{familyId}/...`.

## 5. Документ семьи

Создайте в Firestore документ `families/duo-family` со следующими полями:

| Поле | Тип | Значение |
| --- | --- | --- |
| `name` | string | `Duo` |
| `memberUids` | array | UID первого пользователя, UID второго пользователя |
| `maxMembers` | number | `2` |

Затем создайте два документа подколлекции `families/duo-family/members/{UID}`:

| Поле | Тип | Значение |
| --- | --- | --- |
| `uid` | string | тот же UID |
| `displayName` | string | например `Я` / `Она` |
| `avatarColor` | string | `#FFFFFF` или `#FF0000` |
| `fcmToken` | string | пустая строка (заполнится приложением) |
| `updatedAt` | timestamp | текущее время |

> Если не создать документы вручную, приложение создаст свой профиль при первом
> входе: правила разрешают `create` только для собственного UID.
> Состав `memberUids` клиент изменить не может — это и есть «жёстко двое».

Если хотите другой идентификатор семьи, задайте его в `local.properties`:

```properties
DUO_FAMILY_ID=my-family-id
```

и создайте документ `families/my-family-id`. CI/release по умолчанию используют
`duo-family`, поэтому для release-сборки оставьте это значение или передайте
`-PDUO_FAMILY_ID=...` в команду Gradle.

## 6. Публикация правил безопасности

```bash
firebase login
firebase use --add          # выберите созданный проект, алиас default
firebase deploy --only firestore:rules,storage:rules
```

Либо скопируйте содержимое `firestore.rules` и `storage.rules` в соответствующие
вкладки консоли Firebase и нажмите **Publish**. Проверьте в **Rules Playground**:
запрос от третьего UID к `families/duo-family/tasks/x` должен быть отклонён.

## 7. GitHub Secrets для CI/CD

**Settings → Secrets and variables → Actions → New repository secret**:

| Secret | Что положить |
| --- | --- |
| `GOOGLE_SERVICES_JSON_BASE64` | `base64 -w0 app/google-services.json` |
| `KEYSTORE_BASE64` | `base64 -w0 duo-release.jks` |
| `KEYSTORE_PASSWORD` | пароль keystore |
| `KEY_ALIAS` | алиас ключа (например `duo`) |
| `KEY_PASSWORD` | пароль ключа |

Создайте keystore один раз и храните его в надёжном месте (НЕ в репозитории):

```bash
keytool -genkeypair -v -keystore duo-release.jks -alias duo \
  -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 duo-release.jks      # → KEYSTORE_BASE64
base64 -w0 app/google-services.json   # → GOOGLE_SERVICES_JSON_BASE64
```

`android-ci.yml` работает без секретов: он копирует
`app/google-services.json.example` и собирает debug APK с заглушкой.
`release.yml` запускается тегом `v*` и подставляет настоящие значения.

## 8. Локальная сборка и установка

```bash
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Release с подписью:

```bash
export DUO_RELEASE_STORE_FILE="$PWD/duo-release.jks"
export KEYSTORE_PASSWORD='...' KEY_ALIAS='duo' KEY_PASSWORD='...'
./gradlew assembleRelease
```

## 9. Что проверить вручную на двух телефонах

1. Установите APK на оба телефона, войдите обоими аккаунтами из п. 3.
2. Первый вход — при включённом интернете: после Splash откроется «Сегодня»
   с дружелюбной пустой заглушкой.
3. Выключите интернет и перезапустите приложение: сессия восстановится из кэша,
   разделы останутся доступны (состояние Empty, а не ошибка).
4. BottomBar: 5 вкладок; «Ещё» открывает все остальные разделы и «Настройки».
5. В «Настройках» видны `duo-family`, оба участника, версия `0.1.0` и кнопка
   «Выйти». После выхода снова появляется экран входа с сохранённым e-mail.
6. Попробуйте войти третьим аккаунтом: приложение разлогинит его и покажет
   сообщение «Этот аккаунт не привязан к семье Duo».
7. Проверьте Firestore: у каждого `members/{UID}` заполнился `fcmToken`.
8. В GitHub Actions после push зелёный workflow `Android CI` с артефактом
   `duo-debug-apk`; тег `v0.1.0` создаёт Release с подписанным APK.
