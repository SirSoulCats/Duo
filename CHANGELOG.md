# Changelog

Все заметки о релизах Duo. Формат — [Keep a Changelog](https://keepachangelog.com/ru/1.1.0/).

## [0.1.0] - 2026-12-09

### Добавлено
- **Шаг 0.1**: концепты 4 адаптивных иконок Duo (Light / Dark / Nothing / Cozy),
  слой `monochrome`, SVG + Android VectorDrawable исходники, превью cozy-фонов.
- **Фундамент проекта**: Gradle Kotlin DSL (Gradle 9.7.1, AGP 9.3.2, Kotlin 2.3.0),
  Version Catalog, Hilt, полная структура `app.duo.home`.
- **Dual Theme Engine**: Light / Dark / System / AMOLED, Material You Dynamic Color,
  8 уютных палитр + Color Picker с OKLab-генератором гармоничных схем.
- **Nothing OS Mode**: тумблер «Стиль Nothing OS (Дизайн любимой)», AMOLED-чёрный,
  красный акцент #FF0000, dot-matrix типографика (Handjet).
- **AppIconManager**: 4 переключаемые иконки через `activity-alias`,
  режим «Автоматически под тему» + ручной выбор, поддержка `<monochrome>`.
- **Cozy-фоны**: `DuoScreenContainer` с узорами (Дашборд/Рецепты/Задачи/Финансы),
  тумблер и ползунок прозрачности 0–20%.
- **Навигация**: BottomBar (Главная, Настройки) + экраны Внешнего вида, Иконки,
  Устройств и Аккаунта; состояния Loading / Empty / Error, русский UI, хаптики.
- **Firebase**: Auth (email/password), семья `families/{familyId}/members/{userId}`,
  мульти-девайс `devices[]` с «Основным телефоном», Firestore offline-first,
  Security Rules в `firestore.rules`.
- **CI/CD**: `android-ci.yml` (сборка + unit-тесты + APK-артефакт),
  `release.yml` (подписанный APK → GitHub Release с заметками из CHANGELOG).
- **Документация**: README, ROADMAP, ARCHITECTURE, docs/SETUP (Firebase + Secrets).
- **Unit-тесты**: OKLab-математика, генератор схем, настройки темы, валидация форм.

[0.1.0]: https://github.com/SirSoulCats/Duo/releases/tag/v0.1.0
