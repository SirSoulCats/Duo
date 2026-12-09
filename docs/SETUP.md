# SETUP — Duo

## 1. Создание Firebase-проекта (бесплатно)

1. Откройте https://console.firebase.google.com → «Add project» → имя `duo-home`.
2. Отключите Google Analytics (не нужен) → Create.
3. **Authentication:** Build → Authentication → Get started → Sign-in method → Email/Password → Enable → Save.
4. **Cloud Firestore:** Build → Firestore Database → Create database → Production mode → регион `europe-west1` (или ближайший) → Create.
5. **Cloud Messaging:** Project Settings → Cloud Messaging — ничего включать не нужно (FCM HTTP v1 доступен по умолчанию).
6. **Android app:** Project Settings → General → Your apps → Android (иконка) → package name `app.duo.home` → Register → скачайте `google-services.json` → положите в `app/google-services.json` (в `.gitignore`, не коммитится).
   - Для debug-сборки (`app.duo.home.debug`) добавьте второй Android app с тем же `google-services.json` (или SHA-1 debug — см. ниже) — либо используйте один файл и `applicationIdSuffix` (Firebase Auth работает по `applicationId`, поэтому для `.debug` нужен отдельный app + свой `google-services.json` в `app/src/debug/`). Проще: в `app/src/debug/google-services.json` положите файл для `app.duo.home.debug`.

## 2. Два пользователя и familyId

1. В приложении: Регистрация → email/пароль → введите `familyId` (придумайте, например `duo-ivan-anna`) → создаётся `families/{familyId}/members/{uid}`.
2. Второй человек регистрируется с тем же `familyId` — он попадёт в ту же семью.
3. Проверка: Firebase Console → Firestore → `families/{familyId}/members` — должны быть 2 документа.

## 3. Security Rules (Firestore)

Firestore Database → Rules → вставьте (см. `ARCHITECTURE.md`) → Publish.

Полный вариант с созданием семьи:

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
      allow create: if isSignedIn();
      allow read, update, delete: if isMember(familyId);
      match /members/{uid} {
        allow create: if isSignedIn() && request.auth.uid == uid;
        allow read, update: if isMember(familyId);
      }
      match /{col}/{doc} {
        allow read, write: if isMember(familyId);
      }
    }
  }
}
```

## 4. GitHub Secrets для CI

Repository → Settings → Secrets and variables → Actions → New repository secret:

| Secret | Значение |
|---|---|
| `GOOGLE_SERVICES_JSON_BASE64` | `base64 -w0 app/google-services.json` |
| `KEYSTORE_BASE64` | `base64 -w0 duo-release.jks` |
| `KEYSTORE_PASSWORD` | пароль keystore |
| `KEY_ALIAS` | alias ключа |
| `KEY_PASSWORD` | пароль ключа |

Keystore (один раз):

```bash
keytool -genkeypair -v -keystore duo-release.jks -alias duo -keyalg RSA -keysize 2048 -validity 10000
```

## 5. Сборка

```bash
gradle wrapper --gradle-version 8.11.1   # один раз, если нет gradle-wrapper.jar
./gradlew assembleDebug                 # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest             # unit-тесты
```

Релиз: `git tag v0.1.0 && git push origin v0.1.0` → CI соберёт подписанный APK и создаст Release.

## 6. Разрешения на устройстве

- Уведомления: системный запрос при первом запуске.
- Календарь (Фаза 2): `READ_CALENDAR`/`WRITE_CALENDAR` или fallback Intent INSERT.
- NotificationListener / Accessibility (Фаза 6–7): экран Настроек → «Разрешения» содержит карточку-инструкцию «Разрешить настройки с ограниченным доступом» (Android 14–16) + кнопка `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.
