# Настройка Duo с нуля

Пошаговая инструкция: Firebase → два пользователя → секреты CI → первый APK.
Всё в бесплатных лимитах (Spark-план), платные функции не используются.

## 1. Firebase-проект

1. Откройте [console.firebase.google.com](https://console.firebase.google.com) → **Добавить проект**.
   Имя, например `duo-home`. Google Analytics можно отключить.
2. В проекте: **Authentication → Начать** → вкладка **Sign-in method** → включите
   **Email/Password** (остальное не нужно, вход по телефону/Google не используем).
3. **Firestore Database → Создать базу**:
   - режим: **Production mode** (правила зальём свои);
   - регион: ближайший к вам, например `europe-west3` (Франкфурт) — сменить потом нельзя.
4. **Project settings → Ваши приложения → Android** — добавьте **два** приложения:

   | Название | Package name |
   |---|---|
   | Duo | `app.duo.home` |
   | Duo (debug) | `app.duo.home.debug` |

   SHA-1 для нашего сценария не нужен (входа через Google нет).
5. Скачайте `google-services.json` **основного** приложения и положите в `app/google-services.json`.
   В файле должен быть `client` и для `app.duo.home`, и для `app.duo.home.debug`
   (если второго нет — скачайте конфиг ещё раз после добавления обоих приложений;
   сервис Google Services падает с ошибкой «No matching client found for package name»).

## 2. Правила Firestore

1. **Firestore Database → Rules** → вставьте содержимое файла [`firestore.rules`](../firestore.rules) → **Publish**.
2. Или из терминала: `firebase deploy --only firestore:rules` (нужен `firebase-tools`).

Индексы не требуются: все запросы — равенство по одному полю + подколлекции.

## 3. Первые два пользователя

1. Установите APK (см. `README.md`).
2. Телефон №1: «Создать наш аккаунт» → имя, почта, пароль ≥ 6 символов → «Создать семью».
   Появится код из 6 символов.
3. Телефон №2: тот же APK → «Создать наш аккаунт» (другая почта) → «Присоединиться по коду» → введите код.
4. Проверка: в Firebase Console → Firestore появятся
   `users/{uid}` (два документа), `families/{familyId}` и `families/{familyId}/members/{uid}` (два участника).

## 4. Секреты GitHub Actions

**Settings → Secrets and variables → Actions → New repository secret**:

| Секрет | Что это | Обязателен |
|---|---|---|
| `GOOGLE_SERVICES_JSON_BASE64` | `base64 -w0 app/google-services.json` | да, иначе APK соберётся, но без Firebase |
| `KEYSTORE_BASE64` | `base64 -w0 release.keystore` | для релиза |
| `KEYSTORE_PASSWORD` | пароль хранилища | для релиза |
| `KEY_ALIAS` | например `duo` | для релиза |
| `KEY_PASSWORD` | пароль ключа | для релиза |

Создание keystore (один раз, храните файл и пароли):

```bash
keytool -genkeypair -v -keystore release.keystore -alias duo \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass <пароль> -keypass <пароль> \
  -dname "CN=Duo, OU=Family, O=Duo, L=Home, S=Home, C=RU"
base64 -w0 release.keystore > release.keystore.b64   # содержимое → в секрет
```

> Без `KEYSTORE_BASE64` релизная сборка выпустит неподписанный APK — установить его нельзя.

## 5. Локальная сборка

```bash
cp app/google-services.json.example app/google-services.json   # или свой из консоли
./gradlew assembleDebug          # APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # unit-тесты
```

Нужен JDK 17+ (в CI используется 21) и Android SDK 36 (`local.properties` или `ANDROID_HOME`).

## 6. Релиз

```bash
git tag v0.1.0
git push origin v0.1.0
```

Тег `v*` запускает `release.yml`: сборка подписанного APK, заметки из `CHANGELOG.md`,
публикация GitHub Release. Разрешения для получателей: **Settings → Actions → General →
Workflow permissions → Read and write permissions**.

## 7. Частые проблемы

| Симптом | Причина / решение |
|---|---|
| `No matching client found for package name 'app.duo.home.debug'` | В `google-services.json` нет второго приложения — добавьте `app.duo.home.debug` в Firebase и обновите файл |
| `PERMISSION_DENIED` при создании семьи | Не опубликованы `firestore.rules` |
| «Нет интернета» при входе | Проверьте, что Email/Password включён в Authentication |
| Иконка не сменилась | Сверните и разверните меню приложений; на некоторых лаунчерах нужно перезапустить лаунчер |
| Вход по коду не находит семью | Код чувствителен к регистру только визуально — он приводится к верхнему регистру; проверьте, что правило `families` разрешает чтение |
