# Changelog — Duo

Формат: [Keep a Changelog](https://keepachangelog.com/ru/1.0.0/), версионирование — SemVer.

## [Unreleased]

### Шаг 0.1 — Концепты
- 4 вариации иконки Duo (Светлая / Тёмная / Nothing / Символичная) + 4 уютных фона, PNG-превью в `docs/concepts/`.
- SVG-версии всех иконок (`docs/concepts/svg/`) и руководство по палитре/мотивам (`docs/CONCEPTS.md`).

### Фаза 0 — Фундамент
- Структура проекта `app.duo.home` (Kotlin 2.1, Compose + Material 3, Hilt, DataStore, Firebase).
- Dual Theme Engine: Light/Dark/System/AMOLED + 8 пресетов + свой цвет + Dynamic Color + Nothing OS Mode.
- `AppIconManager` + 4 `activity-alias` с `<monochrome>`, авто/ручной выбор.
- `DuoScreenContainer` с полупрозрачными фонами (тумблер + ползунок 0–20%).
- Навигация BottomBar + экраны Внешнего вида / Иконок / Устройств.
- Firebase Auth + `familyId` + мульти-девайс регистрация.
- CI/CD: debug APK + тесты, Release по тегу `v*` с подписью из Secrets.
