# SETUP — как поднять Duo с нуля (0 ₽)

## 0. Откуда брать APK (ничего собирать самому не нужно)

Сборку делает GitHub Actions после каждого изменения в репозитории. Готовый файл всегда лежит по постоянной ссылке:

**https://github.com/SirSoulCats/Duo/releases/tag/test-latest** → файл `Duo-debug-latest.apk`

1. Откройте ссылку на телефоне (репозиторий приватный — нужно войти в свой GitHub в браузере).
2. Нажмите на `Duo-debug-latest.apk`, после загрузки откройте файл → «Разрешить установку из этого источника» → «Установить».
3. Следующие сборки ставятся **поверх** старой, ничего удалять не нужно (все тестовые сборки подписаны одним ключом `app/debug.keystore`).

В описании релиза видно, подключён ли Firebase (✅/⚠️). Пока не сделан раздел 1, приложение запустится, но вход и синхронизация работать не будут.

## 1. Firebase за 10 минут (план Spark, бесплатно, карта не нужна)

### Шаг 1. Проект
1. Откройте https://console.firebase.google.com/ и войдите Google-аккаунтом.
2. **Create a project** → название `Duo` → на шаге Google Analytics переключатель **выключить** → Create project.

### Шаг 2. Вход по e-mail
*Build → Authentication → Get started → вкладка Sign-in method → Email/Password → **Enable** (только верхний переключатель) → Save.*

### Шаг 3. База данных
1. *Build → Firestore Database → Create database.*
2. Location: `europe-west3 (Frankfurt)` или `eur3` — ближе к вам. Менять потом нельзя.
3. Режим: **Start in production mode** → Create.
4. Вкладка **Rules** → удалите всё и вставьте содержимое файла [`firestore.rules`](../firestore.rules) из репозитория → **Publish**.

### Шаг 4. Два Android-приложения
⚙️ (рядом с *Project Overview*) → **Project settings** → внизу **Your apps** → иконка Android:

| № | Android package name | Nickname | SHA-1 |
|---|---|---|---|
| 1 | `app.duo.home.debug` | Duo Debug | не нужен |
| 2 | `app.duo.home` | Duo | не нужен |

После каждого: **Register app** → кнопку *Download google-services.json* на первом можно пропустить → *Next → Next → Continue to console*. Главное — чтобы в списке «Your apps» оказались **оба** пакета.

### Шаг 5. Файл `google-services.json`
> ✅ Для проекта `duohome-a6584` файл уже лежит в репозитории: `app/google-services.json` (оба пакета). Это допустимо, пока репозиторий **приватный**: ключ Firebase для Android не секрет, данные защищают правила Firestore. Если когда-нибудь сделаете репозиторий публичным — удалите файл и перейдите на секрет (ниже).

Вариант через секрет (альтернатива):
1. В *Project settings → Your apps* выберите любое из двух приложений → кнопка **google-services.json** (скачается файл, в нём будут оба пакета).
2. Откройте файл в любом текстовом редакторе (Блокнот) и скопируйте **весь** текст.
3. В GitHub: репозиторий **Duo → Settings → Secrets and variables → Actions → New repository secret**:
   - Name: `GOOGLE_SERVICES_JSON_BASE64`
   - Secret: вставьте скопированный текст файла как есть (base64 не обязателен — CI понимает и обычный JSON).
   - **Add secret**.
4. Напишите в чате «пересобери» (или дождитесь следующего изменения) — новая сборка в `test-latest` будет уже с вашим Firebase (в описании релиза появится ✅).

### Шаг 6. Cloud Messaging (пуши)
Для Фазы 0 ничего делать не нужно — FCM включается вместе с проектом. Для прямых пушей между телефонами (Фаза 6) понадобится сервисный аккаунт — пошаговая инструкция появится вместе с той фазой.

### Шаг 7. После регистрации обоих
*Authentication → Settings → User actions → снять галочку **Enable create (sign-up)*** — база приватная, лишние аккаунты не нужны.

### Индексы Firestore
Запросы Фазы 0 (`memberCount == 1`, `inviteCode == X`) — по одному полю, составные индексы не требуются. Если Firestore попросит индекс позже — в логе будет ссылка для создания в один клик.

## 2. Локальная сборка

Требования: JDK 17, Android SDK (compileSdk 35). Android Studio Ladybug+ подхватит всё сама.

```bash
./gradlew assembleDebug            # debug APK (app.duo.home.debug)
./gradlew testDebugUnitTest        # unit-тесты
./gradlew assembleRelease          # release (без keystore — debug-подпись)
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 3. Ключи подписи

- **Тестовые сборки** (`test-latest`) подписаны общим ключом `app/debug.keystore` (PKCS12, пароль `android`, alias `duo-debug`). Он лежит в репозитории специально: так каждая новая сборка ставится поверх предыдущей на любом телефоне.
- **Релизы `v*`** подписываются отдельным секретным ключом (нужен один раз перед v1.0.0):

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
| `GOOGLE_SERVICES_JSON_BASE64` | содержимое `google-services.json` как есть **или** `base64 -w0 app/google-services.json` |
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
