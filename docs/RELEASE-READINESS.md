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

## Действия владельца — ДО публичного релиза 1.0.0 (обязательно)

- [ ] **Firebase App Check** (S2): Console → App Check → зарегистрировать
      приложение (`app.duo.home`, Play Integrity / DeviceCheck) → включить
      «Enforce». Защита от вызовов API чужими приложениями с украденным конфигом.
      Подробно: `docs/SECURITY.md` §S2.
- [ ] **Правила Firestore под наблюдением:** `firestore.rules` — join 1→2 семьи
      читает `familyId`; после App Check — перепроверить (`rules-tests/`).
- [ ] **Release-keystore:** сейчас при отсутствии секретов `KEYSTORE_*`
      release-APK подписывается debug-ключем (GitHub помечает релиз
      prerelease — так и задумано для тестовых тегов). Для публичного релиза:
      создать keystore, положить `KEYSTORE_BASE64`/`KEYSTORE_PASSWORD`/
      `KEY_ALIAS`/`KEY_PASSWORD` в секреты GitHub (SETUP §4), пересобрать тег.
- [ ] **Privacy policy:** публичная страница (что локально, что уходит в
      Firestore/Gemini-запросы) — обязательно для Google Play.
- [ ] **Прямые push-и на публичном релизе:** сейчас в CI-сборках их нет (S1).
      Варианты: (б) серверный-отправитель (бэкенд/прокси) или (в) restricted
      SA + App Check — выбор и реализация владельца (`docs/SECURITY.md` §S1).
- [ ] **Секрет `FCM_SERVICE_ACCOUNT_JSON`** можно удалить из GitHub Actions —
      workflows его больше не используют (оставлен для локальной истории).

## Проверки перед тегом публичного релиза

- [ ] `./gradlew testDebugUnitTest` зелёный (сейчас: 249).
- [ ] `rules-tests/` прогнать локально/в CI.
- [ ] CHANGELOG: секция `[Unreleased]` свёрнута в новую версию (RELEASING §1).
- [ ] Тест на чистой установке: вход, сопряжение, фон → прямые push-и.
