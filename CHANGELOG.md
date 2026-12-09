# Changelog

Все заметные изменения проекта Duo фиксируются здесь.
Формат основан на [Keep a Changelog](https://keepachangelog.com/ru/1.1.0/),
версии соответствуют фазам из [ROADMAP.md](ROADMAP.md).

## [0.1.0] - 2026-12-09

### Добавлено

- Фаза 0: Android-проект на Gradle Kotlin DSL с Version Catalog и Gradle wrapper 9.9.2;
  AGP 9.5.3, Kotlin 2.4.21, compileSdk 37.1, minSdk 26, targetSdk 37.
- Документация репозитория: README, ROADMAP, ARCHITECTURE, docs/SETUP.md, LICENSE
  (All Rights Reserved), .gitignore для Android и Firebase-конфигов.
- CI/CD: `android-ci.yml` (unit-тесты + debug APK + artifact на каждый push) и
  `release.yml` (тег `v*`: подпись APK из GitHub Secrets, GitHub Release с заметками
  из CHANGELOG.md).
- Compose UI: Splash, тёмная монохромная тема с красным акцентом #FF0000 и
  моноширинными dot-matrix подписями, Navigation Compose, BottomBar, экран «Ещё»,
  Настройки и заглушки всех 13 разделов с состояниями Loading / Empty / Error.
- Firebase Auth (e-mail/пароль) с жёсткой привязкой к документу семьи из двух UID;
  правила Firestore и Storage, ограничивающие доступ только своей семьёй.
- Offline-first Firestore (`PersistentCacheSettings`), FCM-токены участников,
  периодическая синхронизация через WorkManager + Hilt, DataStore Preferences
  для последнего e-mail, Hilt DI, Coroutines/Flow, MVVM + Clean Architecture.
- JVM unit-тесты валидации входа, проверки состава семьи, выбора стартового экрана
  и каталога разделов.

### Известные ограничения

- Разделы 1–11 пока представляют собой заглушки; наполнение — по одной фазе.
- Для реального входа нужен настоящий `google-services.json` и документ
  `families/duo-family` с двумя UID (см. docs/SETUP.md).
