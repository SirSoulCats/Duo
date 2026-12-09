# SETUP — как поднять Duo с нуля (0 ₽)

## 1. Firebase (план Spark, бесплатно)

1. Создайте проект в [Firebase Console](https://console.firebase.google.com/) (аналитика не нужна).
2. **Authentication → Sign-in method → Email/Password → Включить.**
3. **Firestore Database → Создать базу** в production-режиме, регион ближе к вам (например `europe-west3`).
4. **Правила безопасности**: откройте вкладку *Rules* и вставьте содержимое файла [`firestore.rules`](../firestore.rules) из репозитория → *Publish*.
5. **Добавьте два Android-приложения** в проект (⚙️ → Project settings → Your apps → Add app → Android):
   - package name `app.duo.home` — релиз;
   - package name `app.duo.home.debug` — debug-сборки (ставятся рядом с релизом).
   SHA-1 можно не указывать (Google Sign-In не используется).
6. Скачайте **`google-services.json`** (он уже будет содержать оба клиента) и положите в `app/google-services.json`. Файл в `.gitignore` — в репозиторий он не попадёт.
7. **Cloud Messaging**: ничего настраивать не нужно для Фазы 0. Для прямых пушей (Фаза 6) понадобится сервисный аккаунт — инструкция появится вместе с фазой.
8. После того как **оба** партнёра зарегистрировались, рекомендуется закрыть регистрацию: *Authentication → Settings → User actions → снять галочку «Enable create (sign-up)»*. База приватная, лишние аккаунты не нужны.

### Индексы Firestore
Запросы Фазы 0 (`memberCount == 1`, `inviteCode == X`) — по одному полю, составные индексы не требуются. Если Firestore попросит индекс позже — он даст ссылку для создания в один клик.

## 2. Локальная сборка

Требования: JDK 17, Android SDK (compileSdk 35). Android Studio Ladybug+ подхватит всё сама.

```bash
./gradlew assembleDebug            # debug APK (app.duo.home.debug)
./gradlew testDebugUnitTest        # unit-тесты
./gradlew assembleRelease          # release (без keystore — debug-подпись)
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 3. Keystore для релиза

```bash
keytool -genkeypair -v -keystore duo-release.jks -alias duo -keyalg RSA -keysize 2048 -validity 10000
```

Для локальной подписи создайте `keystore.properties` (в `.gitignore`):

```
storeFile=/абсолютный/путь/duo-release.jks
storePassword=...
keyAlias=duo
keyPassword=...
```

## 4. Секреты GitHub Actions

*Settings → Secrets and variables → Actions → New repository secret*:

| Секрет | Как получить |
|---|---|
| `GOOGLE_SERVICES_JSON_BASE64` | `base64 -w0 app/google-services.json` |
| `KEYSTORE_BASE64` | `base64 -w0 duo-release.jks` |
| `KEYSTORE_PASSWORD` | пароль хранилища |
| `KEY_ALIAS` | `duo` |
| `KEY_PASSWORD` | пароль ключа |

Без `GOOGLE_SERVICES_JSON_BASE64` CI всё равно соберёт debug APK с заглушкой (вход в аккаунт в нём не заработает — это только проверка компиляции).

## 5. Выпуск версии

1. Обновите `versionCode`/`versionName` в `app/build.gradle.kts` и секцию `## [x.y.z]` в `CHANGELOG.md`.
2. Закоммитьте и поставьте тег:
   ```bash
   git tag v0.1.0 && git push origin v0.1.0
   ```
3. `release.yml` соберёт подписанный `Duo-0.1.0.apk` и создаст GitHub Release с заметками из `CHANGELOG.md`.
4. На телефонах: скачать APK из Releases → разрешить установку из этого источника → установить поверх (подпись та же — данные сохраняются).

## 6. Первый запуск на телефонах

1. **Первый партнёр**: регистрация → профиль → «Создать наш дом в Duo» → на главном экране появится QR и 4-значный код.
2. **Второй партнёр**: регистрация → профиль → приложение само покажет карточку «Найдено пространство Duo от {Имя} ❤️» → «Присоединиться в 1 клик» (или QR / код).
3. На обоих телефонах — конфетти и двойное «сердцебиение» 🎉
4. **Второй/третий смартфон того же аккаунта**: просто войдите — профиль подтянется, появится вопрос «Сделать этот смартфон основным?». Изменить выбор можно в *Настройки → Профиль и пара → Мои смартфоны*.

## 7. Android 13–16: настройки с ограниченным доступом

Для APK не из Google Play система блокирует «Специальные возможности» и «Доступ к уведомлениям» (понадобятся в Фазах 6–7). Инструкция встроена в приложение: *Настройки → Разрешения и фон → «Открыть „О приложении“»* → ⋮ → *«Разрешить настройки с ограниченным доступом»*. Там же — кнопка отключения оптимизации батареи.

## 8. Nothing Phone (3a) Pro

- При первом запуске включается **Nothing OS Style** автоматически; переключить на уютную палитру — *Настройки → Внешний вид*.
- **Essential Glyph**: *Настройки системы → Glyph Interface → Уведомления → Duo* — назначьте паттерны каналам «Еду домой (ETA)», «Срочные „подпихивания“», «Посылка приехала», «Кулинарные таймеры».
- Иконка `DuoIconNothing` (чёрная, точечная, красная точка) включается автоматически в Nothing-режиме; слой `<monochrome>` работает с Nothing Icon Pack.
