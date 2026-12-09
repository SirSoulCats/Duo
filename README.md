# Duo

[![Android CI](https://github.com/SirSoulCats/Duo/actions/workflows/android-ci.yml/badge.svg)](https://github.com/SirSoulCats/Duo/actions/workflows/android-ci.yml)

**Duo** — приватное семейное Android-приложение для двоих. Без рекламы, без аналитики,
без Google Play: APK распространяется через приватные GitHub Releases. Все данные
принадлежат одной семье и хранятся в её документе Firestore.

Текущая версия: **0.1.0 (Фаза 0 — фундамент)**. Реализовано: каркас проекта, CI/CD,
Splash, тёмная тема в стиле Nothing OS, навигация с BottomBar и заглушками всех
разделов, вход по e-mail/паролю с жёсткой привязкой к семье из двух пользователей,
offline-first Firestore, FCM-токены и периодическая синхронизация через WorkManager.
Остальные разделы включаются по одной фазе — см. [ROADMAP.md](ROADMAP.md).

## Возможности (по фазам)

| Фаза | Раздел | Статус |
| --- | --- | --- |
| 0 | Фундамент, тема, навигация, Auth + familyId, CI/CD | ✅ |
| 1 | Дашборд «Сегодня» и pull-to-refresh | ⬜ |
| 2 | Задачи, «Подпихнуть», запись в Google Calendar | ⬜ |
| 3 | Список покупок, режим «В магазине», холодильник | ⬜ |
| 4 | Рецепты, импорт по ссылке, план меню | ⬜ |
| 5 | Финансы, регулярные платежи, счётчики | ⬜ |
| 6 | Статусы, батарея, Glance-виджеты | ⬜ |
| 7 | Промокоды из уведомлений и SMS | ⬜ |
| 8 | Посылки и QR через ML Kit | ⬜ |
| 9 | Вики, аптечка, ТО, важные даты | ⬜ |
| 10 | Сортировщик ссылок и голосовой ввод через Gemini Flash | ⬜ |
| 11 | Экспорт, обновления, тесты, релиз v1.0.0 | ⬜ |

Подробный план с чекбоксами — в [ROADMAP.md](ROADMAP.md), архитектура и правила
безопасности — в [ARCHITECTURE.md](ARCHITECTURE.md).

## Стек (декабрь 2026)

| Компонент | Версия |
| --- | --- |
| Kotlin / KSP / Compose Compiler | 2.4.21 / 2.3.14 / 2.4.21 |
| Android Gradle Plugin / Gradle / JDK | 9.5.3 / 9.9.2 / 21 (source/target 17) |
| minSdk / targetSdk / compileSdk | 26 / 37 / 37.1 |
| Jetpack Compose | BOM 2026.11.01 (Compose 1.13, Material 3) |
| Navigation / Lifecycle / Activity | 2.10.2 / 2.11.1 / 1.13.0 |
| Hilt / androidx.hilt | 2.60.1 / 1.4.0 |
| Coroutines / DataStore / WorkManager | 1.11.0 / 1.3.0 / 2.12.0 |
| Firebase | BoM 35.2.0, google-services 4.6.0 |
| Glance / Coil / Jsoup / ML Kit Barcode | 1.2.0 / 3.7.0 / 1.24.1 / 17.3.0 |
| Material Icons Extended (замороженная библиотека иконок) | 1.7.8 |

> Glance, Coil, Jsoup и ML Kit объявлены в Version Catalog и подключаются к модулю
> в соответствующих фазах. Jsoup 1.24.1 потребует core library desugaring (Фаза 4).

## Структура проекта

```text
Duo/
├── .github/workflows/
│   ├── android-ci.yml          # push: unit-тесты + debug APK + artifact
│   └── release.yml             # tag v*: подписанный release APK + GitHub Release
├── app/
│   ├── build.gradle.kts        # AGP, Compose, Hilt/KSP, подпись release
│   ├── google-services.json.example  # заглушка для CI (не рабочий конфиг!)
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/sirsoulcats/duo/
│       │   │   ├── data/       # Firebase, Firestore, DataStore, WorkManager, FCM
│       │   │   ├── domain/     # модели, интерфейсы репозиториев, use case
│       │   │   ├── di/         # Hilt-модули
│       │   │   └── presentation/  # тема, навигация, экраны, ViewModel
│       │   └── res/            # строки (RU), цвета, тема, иконка
│       └── test/               # JVM unit-тесты чистой логики
├── docs/SETUP.md               # Firebase, два пользователя, секреты CI
├── scripts/extract_release_notes.py
├── gradle/libs.versions.toml   # Version Catalog
├── firestore.rules / storage.rules / firebase.json
├── ARCHITECTURE.md / ROADMAP.md / CHANGELOG.md
└── README.md / LICENSE / .gitignore
```

## Сборка и установка APK

### Локально

1. Установите Android Studio с **JDK 21** и SDK Platform **Android 37.1**
   (`SDK Manager → SDK Platforms → Android 17 / API 37.1`).
2. Выполните шаги из [docs/SETUP.md](docs/SETUP.md) и положите настоящий
   `google-services.json` в `app/google-services.json` (файл в `.gitignore`).
3. Соберите и установите:

```bash
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Release-сборка с подписью:

```bash
export DUO_RELEASE_STORE_FILE=/abs/path/duo-release.jks
export KEYSTORE_PASSWORD='...'
export KEY_ALIAS='duo'
export KEY_PASSWORD='...'
./gradlew assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk
```

### Из GitHub Releases

На каждый push workflow `android-ci.yml` собирает debug APK и прикладывает его
артефактом `duo-debug-apk`. Тег `v*` запускает `release.yml`: подписывает APK
ключом из секретов, создаёт GitHub Release с заметками из `CHANGELOG.md`.
Скачайте `app-release.apk` из релиза и установите на телефоне
(`Настройки → Безопасность → Установка из неизвестных источников`).

## Безопасность и приватность

* Доступ к Firestore/Storage разрешён только двум UID из `families/{familyId}/memberUids`;
  правила — в [ARCHITECTURE.md](ARCHITECTURE.md) и `firestore.rules`.
* `google-services.json`, keystore и пароли в репозиторий не попадают.
* Резервное копирование приложения отключено (`android:allowBackup="false"`).
* Firestore использует дисковый кэш: приложение работает без сети, синхронизация
  произойдёт при появлении интернета.

## Лицензия

Приватный проект. **All Rights Reserved** — см. [LICENSE](LICENSE).
