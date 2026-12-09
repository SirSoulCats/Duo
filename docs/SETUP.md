# Настройка Duo с нуля (Firebase + GitHub)

Инструкция нужна один раз: после неё у семьи будет рабочее приложение
с синхронизацией между смартфонами.

## 1. Firebase-проект (бесплатно, Spark-план)

1. Открой [console.firebase.google.com](https://console.firebase.google.com/) →
   **Add project** → назови, например, `duo-family` (Analytics можно выключить).
2. **Authentication → Sign-in method → Email/Password → Enable**.
3. **Firestore Database → Create database** → режим **Production mode**,
   регион ближе к вам (например, `europe-central2`).
   - Деплой правил: в корне репозитория лежит `firestore.rules`:
     ```bash
     npm i -g firebase-tools
     firebase login
     firebase use duo-family
     firebase deploy --only firestore:rules
     ```
     Или вставь содержимое `firestore.rules` в консоли: Firestore → Rules.
4. **Cloud Messaging** — включён по умолчанию, ключ сервера для FCM HTTP v1
   понадобится в Фазе 6 (Service Account JSON).

## 2. Приложения Android в Firebase

Приложение использует `applicationIdSuffix = ".debug"`, поэтому зарегистрируй
**два** Android-приложения (один google-services.json вмещает оба клиента):

| Пакет | Зачем |
|---|---|
| `app.duo.home` | релизная сборка |
| `app.duo.home.debug` | debug-сборка (стоит рядом с релизной) |

**Project settings → Your apps → Android** → добавь оба пакета →
скачай итоговый `google-services.json` → положи в `app/google-services.json`
(заменив placeholder).

> `google-services.json` — не секрет (он попадает внутрь APK), его можно
> коммитить в приватный репозиторий. Но в CI он подставляется из секрета,
> чтобы репозиторий оставался переносимым.

## 3. Создание пользователей

1. **Authentication → Users → Add user** — почта + пароль (например, для девушки).
2. Запусти приложение → вкладка **Настройки → Аккаунт и семья** →
   во вкладке **«Создать семью»** введи имя, почту и пароль — появится
   **семейный код**.
3. На втором смартфоне (и на третьем!) войди тем же аккаунтом **или**
   создай отдельный аккаунт и во вкладке **«По коду»** введи семейный код.
   Все смартфоны появятся в **Настройки → Устройства**.

## 4. GitHub Secrets (для CI/CD)

**Settings → Secrets and variables → Actions → New repository secret**:

| Секрет | Содержимое |
|---|---|
| `GOOGLE_SERVICES_JSON_BASE64` | `base64 -w0 app/google-services.json` |
| `KEYSTORE_BASE64` | `base64 -w0 duo-release.keystore` |
| `KEYSTORE_PASSWORD` | пароль keystore |
| `KEY_ALIAS` | имя ключа |
| `KEY_PASSWORD` | пароль ключа |

Keystore для релиза (один раз):
```bash
keytool -genkey -v -keystore duo-release.keystore -alias duo -keyalg RSA \
  -keysize 2048 -validity 10000
```

## 5. Релиз

```bash
# поднять версию в app/build.gradle.kts (versionName / versionCode),
# записать изменения в CHANGELOG.md, затем:
git tag v0.1.0
git push origin v0.1.0
```

Workflow `release.yml` соберёт подписанный APK и создаст GitHub Release
с заметками из `CHANGELOG.md` — его можно скачать со смартфона и установить.

## 6. Разрешения на смартфонах (Android 14–16)

APK, установленный не из Google Play, попадает под **Restricted Settings** —
для `NotificationListenerService` и `AccessibilityService` (Фазы 6–7) нужно:
**Настройки приложения → ⋮ → «Разрешить настройки с ограниченным доступом»**.
В приложении для этого будет карточка-инструкция с кнопкой открытия системного
экрана. Также включи «Не оптимизировать батарею» (кнопка в приложении),
чтобы синхронизация и статусы не засыпали.
