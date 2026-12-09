# Duo · Настройка с нуля

Пошагово: Firebase → два пользователя → подпись → CI. Всё бесплатно, лимитов
бесплатного тарифа (Spark) для двоих человек хватает с огромным запасом.

---

## 1. Firebase-проект

1. Откройте [console.firebase.google.com](https://console.firebase.google.com) → **Создать проект**.
   Название, например `duo-family`. Google Analytics можно выключить — Duo ей не пользуется.
2. **Добавить приложение → Android**:
   - Имя пакета **`app.duo.home`** (важно: точка в конце не нужна).
   - Псевдоним: `Duo`.
   - SHA-1 не обязателен: вход по email/паролю, без Google Sign-In.
3. Скачайте **`google-services.json`** и положите в `app/google-services.json`.
   Файл в `.gitignore` — коммитить его нельзя (в нём API-ключ).

> Debug-сборка имеет `applicationId = app.duo.home.debug`. Чтобы пуши работали и в debug,
> добавьте в Firebase второе Android-приложение с пакетом `app.duo.home.debug` —
> файл `google-services.json` содержит несколько клиентов, это нормально.

## 2. Включить сервисы

| Сервис | Где | Настройка |
|---|---|---|
| **Authentication** | Build → Authentication → Sign-in method | Включить **Email/Password**, остальные выключить |
| **Cloud Firestore** | Build → Firestore Database → Create database | Режим **Production**, регион `europe-west1` (ближе к РФ) |
| **Cloud Messaging** | Engage → Messaging | Работает из коробки, ключ сервера не нужен для FCM v1 из приложения |
| **Storage** | — | **Не включать.** Duo не использует Firebase Storage |

### Правила Firestore

Build → Firestore → Rules → вставьте содержимое раздела
[«Firestore Security Rules»](../ARCHITECTURE.md#6-firestore-security-rules) из `ARCHITECTURE.md`
и нажмите **Publish**.

### Индексы

Первое время Firestore будет предлагать создать составные индексы при запросах —
в консоли появляется ссылка «Create index». Нажмите её. Готовый список появится
в Фазе 2 (когда добавим фильтры задач), файл `firestore.indexes.json` уже запланирован.

## 3. Два пользователя

Приложение само создаёт аккаунт при первом входе (email + пароль). Порядок:

1. Установите APK **на свой телефон** → войдите своим email → Duo создаст семью и
   покажет **код-приглашение из 6 символов** (например `K7M2QX`).
2. На её Nothing Phone: войдите её email → введите этот код → она попадёт в ту же семью.
3. Готово: у обоих одинаковые задачи, покупки и статусы, но **разные телефоны**.

Пароли: минимум 6 символов (требование Firebase). Придумайте общий «семейный» пароль
или запишите в менеджер паролей.

## 4. Подпись релиза

```bash
# 1. Один раз создаём keystore (храните его вечно — без него обновления невозможны)
keytool -genkeypair -v \
  -keystore duo-release.jks \
  -alias duo \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -storepass ВАШ_ПАРОЛЬ -keypass ВАШ_ПАРОЛЬ \
  -dname "CN=Duo, OU=Family, O=Duo, L=Stavropol, S=Stavropol, C=RU"

# 2. Кодируем в base64 — это и есть секрет для GitHub
base64 -w0 duo-release.jks > duo-release.jks.b64
```

**Сохраните `duo-release.jks` в надёжном месте** (не в репозитории!). Если потерять —
придётся переустанавливать приложение с нуля на обоих телефонах.

Локальная сборка релиза: создайте `keystore.properties` в корне (в `.gitignore`):

```properties
storeFile=/абсолютный/путь/duo-release.jks
storePassword=пароль
keyAlias=duo
keyPassword=пароль
```

## 5. Секреты GitHub

Settings → Secrets and variables → Actions → **New repository secret**:

| Секрет | Значение |
|---|---|
| `KEYSTORE_BASE64` | содержимое `duo-release.jks.b64` (одна строка) |
| `KEYSTORE_PASSWORD` | пароль store |
| `KEY_ALIAS` | `duo` |
| `KEY_PASSWORD` | пароль ключа |
| `GOOGLE_SERVICES_JSON_BASE64` | `base64 -w0 app/google-services.json` |

Проверка: `base64 -w0 app/google-services.json | head -c 40` — должно начинаться с `ewo`.

> `android-ci.yml` работает и без секретов: подкладывает заглушку и собирает
> офлайн-версию. `release.yml` без секретов падает намеренно — релиз без Firebase
> и без подписи выпускать нельзя.

## 6. Первый релиз

```bash
git tag v0.1.0
git push origin v0.1.0
```

CI соберёт подписанный APK и опубликует GitHub Release; заметки берутся из секции
`## [0.1.0]` в `CHANGELOG.md`. APK появится в Releases через ~5 минут.

## 7. Проверка на телефоне

- [ ] Установка проходит без «Приложение не установлено».
- [ ] Иконка меняется в Настройки → Оформление → Иконка (и на Nothing — без перезагрузки лаунчера).
- [ ] Тема переключается: Светлая / Тёмная / AMOLED / Nothing.
- [ ] Ползунок прозрачности узора меняет фон на всех экранах.
- [ ] Уведомления приходят (проверьте: Engage → Messaging → Send test message по FCM-токену).
- [ ] На Nothing Phone канал `duo_nudge_urgent` виден в настройках Glyph и его можно привязать к полоскам.
- [ ] Второй человек видит статус первого и наоборот.

## 8. Если что-то не так

| Симптом | Причина / решение |
|---|---|
| `File google-services.json is missing` | Файла нет в `app/`. Положите его или соберите через CI |
| Приложение работает, но «Офлайн» в настройках | Firebase не инициализировался: проверьте пакет в `google-services.json` (`app.duo.home`) |
| Пуш не приходит | Нет разрешения на уведомления, или устройство экономит батарею → Настройки → Разрешения |
| Доступность «серая» и не включается | Restricted Settings: три точки ⋮ → «Разрешить настройки с ограниченным доступом» |
| Иконка не сменилась | Лаунчер кэширует: сверните все приложения и снова откройте список |
| `ERROR_USER_NOT_FOUND` при входе | Норма: Duo сама создаёт аккаунт при первом входе |
