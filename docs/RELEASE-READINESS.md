# Release readiness — чек-лист владельца (Duo 0.9.0 → публичный 1.0.0)

> Честный статус приведения релиза к публичному виду. Ведёт владелец проекта;
> прогресс по пунктам S1/S2 — в `docs/SECURITY.md`, порядок выпуска — в
> `docs/RELEASING.md`. Обновлять после каждого выполненного пункта.

## Готово в коде/CI (PR-1…PR-8, 12.12.2026)

- [x] **S1 — ключ FCM убран из release-сборок:** шаг из `release.yml` удалён,
      ни один CI-workflow не кладёт ключ сервисного аккаунта в APK
      (`docs/SECURITY.md` §S1). Прямые push-и — только локальная сборка (SETUP Шаг 6).
- [x] **Аудит безопасности 22.12.2026** (`docs/AUDIT-2026-12-22.md`) —
      закрытые пункты PR-1…PR-7: FLAG_SECURE, биометрия, rules-tests, PII-сканы.
- [x] **Baseline profile:** генератор + `baseline-profile.yml` (GMD, commit-back).
- [x] **Документация релиза:** CHANGELOG [0.9.0], ROADMAP, README, RELEASING, SECURITY.
- [x] **Этапы плана 23.12.2026:** ① надёжность ИИ-парсеров (0.9.3,
      function calling), ② перф старта (0.9.4, TTFD/StrictMode/conditional
      composition), ③ безопасность (0.9.5, ключ Gemini в SecureKeyStore),
      ④ чек-лист этого файла → версия 1.0.0/100000.
- [x] **Релиз `v1.0.0` выпущен** 23.12.2026: run `51434195195`, обычный
      релиз (не prerelease), APK подписан release-keystore.

## Действия владельца — ДО публичного релиза 1.0.0 (обязательно)

- [ ] **Firebase App Check** (S2): Console → App Check → зарегистрировать
      приложение (`app.duo.home`, Play Integrity / DeviceCheck) → включить
      «Enforce». Защита от вызовов API чужими приложениями с украденным конфигом.
      Подробно: `docs/SECURITY.md` §S2.
      *Решение владельца 23.12.2026: **отложено («позже»)**. Порядок: Play
      Console (Link Cloud project) → регистрация в Firebase (SHA-256 release:
      `DC:31:B8:4F:…:9F:93`) → SDK в релизе (задача агента) → Enforce.
      Enforce без SDK НЕЛЬЗЯ — блокирует все запросы.*
- [ ] **Правила Firestore под наблюдением:** `firestore.rules` — join 1→2 семьи
      читает `familyId`; после App Check — перепроверить (`rules-tests/`).
- [x] **Release-keystore** (агент, 23.12.2026): сгенерирован
      `keystore-1.0.0/duo-release.p12` (PKCS12, RSA-3072, 30 лет) + пароли —
      каталог в `.gitignore`; `storeType = "PKCS12"` в `app/build.gradle.kts`;
      шаги подстановки ключа в `release.yml` и `android-ci.yml`.
      **ВЫПОЛНЕНО:** владелец добавил 4 секрета `KEYSTORE_*` (23.12.2026),
      релиз `v1.0.0` собран и подписан release-ключем — GitHub-релиз обычный
      (`prerelease: false`), `Duo-1.0.0.apk` 71 600 416 байт.
- [x] **Privacy policy** — текст написан: `docs/PRIVACY.md` (23.12.2026,
      SDK-зависимости проверены: только Firebase Auth/Firestore/Messaging,
      аналитики/рекламы нет). Осталось: опубликовать по URL (см. пункт ниже)
      и вставить в Play Console.
- [ ] **Прямые push-и на публичном релизе:** сейчас в CI-сборках их нет (S1).
      Варианты: (б) серверный-отправитель (бэкенд/прокси) или (в) restricted
      SA + App Check — выбор и реализация владельца (`docs/SECURITY.md` §S1).
      *Решение владельца 23.12.2026: **отложено** — фон ≤15 мин приемлем;
      вернуться после публикации в Play, предпочтительно (б).*
- [x] Секрет `FCM_SERVICE_ACCOUNT_JSON` — **удалён владельцем 23.12.2026**
      (веб-UI GitHub). Ранее проверено: в workflow-файлах секрет не
      используется нигде ✓.
- [ ] **Хостинг privacy-URL:** `docs/PRIVACY.md` задеплоить (GitHub Pages /
      веб-сервер) и вставить URL в Play Console → «Политика
      конфиденциальности» **до** отправки релиза.
      *Статус 23.12.2026: **не срочно** — публикация в Play отложена
      (решение владельца: сначала тест с друзьями).*

## Проверки перед тегом публичного релиза

- [x] `./gradlew testReleaseUnitTest` зелёный (268 @Test на 23.12.2026; CI
      android-ci job «Unit tests» на каждом PR/push).
- [x] `rules-tests/` — job `firestore-rules` в CI (android-ci, зелёный на 23.12).
- [x] CHANGELOG: секция `[1.0.0]` создана, `[Unreleased]` свёрнута (RELEASING §1).
- [ ] Тест на чистой установке: вход, сопряжение, фон → прямые push-и.
      *После смены подписи (debug → release-keystore) установка 1.0.0 поверх
      0.9.x невозможна — один раз удалить и поставить заново, вход/данные
      вернутся из Firestore.*
      *Статус 23.12.2026: отложена вместе с публикацией (тест с друзьями
      идёт от текущих сборок).*
