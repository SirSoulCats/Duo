# ROADMAP — Duo

Работа идёт строго по фазам. Каждая фаза завершается коммитом (Conventional Commits), записью в `CHANGELOG.md` и отметкой здесь.

## Шаг 0.1 — Концепты иконок и фонов ✅
- [x] 4 вариации иконки: `DuoIconLight`, `DuoIconDark`, `DuoIconNothing`, `DuoIconCozy` (PNG-концепты + VectorDrawable + `<monochrome>`).
- [x] Примеры полупрозрачных фоновых узоров (SVG-превью + Canvas-реализация).

## Фаза 0 — Фундамент, CI/CD, Онбординг, Профиль и Сопряжение ✅
- [x] Структура проекта `app.duo.home` (Gradle KTS, Version Catalog, wrapper 8.11.1, AGP 8.10, Kotlin 2.1).
- [x] `README.md`, `ROADMAP.md`, `ARCHITECTURE.md`, `CHANGELOG.md`, `.gitignore`, `LICENSE`, `docs/SETUP.md`, `docs/DESIGN.md`, `firestore.rules`.
- [x] CI: `android-ci.yml` (debug APK + unit-тесты + artifact), `release.yml` (подписанный APK + GitHub Release из `CHANGELOG.md`).
- [x] Dual Theme Engine: Light/Dark/System/AMOLED, Material You, 8 палитр + Color Picker, Nothing OS Mode, авто-определение Nothing Phone.
- [x] `AppIconManager`: 4 `activity-alias`, авто/ручной режим, `<monochrome>`.
- [x] `DuoScreenContainer` + Cozy Backgrounds (тумблер, прозрачность 0–20 %).
- [x] Онбординг: Auth → Profile (аватар WebP 256², имя, обращение, цвет, ДР) → Pairing (авто-поиск, QR, код) → Celebration.
- [x] Мульти-девайс: список устройств, диалог нового смартфона, основной телефон, FCM-токены, heartbeat.
- [x] Экран «Профиль и пара»; экран разрешений (Restricted Settings, батарея, уведомления).
- [x] `applicationIdSuffix = ".debug"`.

## Фаза 1 — Дашборд «Сегодня» ⬜
- [ ] Шапка с переплетёнными аватарками, карточки: статус партнёра, задачи на сегодня, ужин, посылки, промокоды, даты, баланс.
- [ ] Умный буфер обмена (ссылка / промокод в 1 тап), pull-to-refresh, анимации, нижняя навигация.

## Фаза 2 — Задачи (TickTick-style) ⬜
- [ ] Приоритеты, теги, подзадачи, повторы, ротация «Чья очередь», «Подпихнуть», фильтры.
- [ ] Автозапись «✅ {название}» в личный Google Calendar через `CalendarContract`.

## Фаза 3 — Список покупок и Холодильник ⬜
- [ ] Realtime-список, отделы, режим «В магазине» + Live Update, подсказки из `purchaseHistory`, холодильник «Съешь меня скоро».

## Фаза 4 — Рецепты и Меню ⬜
- [ ] CRUD, импорт по ссылке (Jsoup + schema.org/Recipe), порции, «Приготовить», таймеры из шагов, план на неделю.

## Фаза 5 — Финансы, Чеки и ЖКХ ⬜
- [ ] Расходы, деление, QR чеков ФНС (ML Kit), баланс, повторяющиеся платежи, счётчики.

## Фаза 6 — Статусы заботы и Экосистема Nothing Phone (3a) Pro ⬜
- [ ] Статусы + ETA + батарея + тихие часы; универсальный Glance-виджет (4 вкладки, 2 скина, keyguard).
- [ ] Quick Settings Tiles: Capture / Status / QuickAdd / ParcelQr; Essential Key (`DuoHardwareKeyService`).

## Фаза 7 — Авто-парсер промокодов ⬜
## Фаза 8 — Посылки и ПВЗ ⬜
## Фаза 9 — Домашняя Вики, Аптечка, ТО дома и Радар дат ⬜
## Фаза 10 — Сортировщик ссылок и Умный голосовой ввод (Gemini) ⬜
## Фаза 11 — Полировка и Релиз v1.0.0 ⬜
