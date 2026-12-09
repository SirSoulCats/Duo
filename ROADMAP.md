# Roadmap Duo

Работаем строго по фазам: завершил фазу → коммит (Conventional Commits) →
обновить `CHANGELOG.md` и отметить чекбокс здесь → ждать «продолжай».

## Шаг 0.1 — Концепты дизайна ✅
- [x] 4 адаптивные вариации иконки Duo (Light / Dark / Nothing / Cozy) + слой `<monochrome>`
- [x] SVG + Android VectorDrawable исходники (`docs/design/`, `res/drawable`, `res/mipmap-anydpi-v26`)
- [x] Превью полупрозрачных фоновых узоров (Дашборд / Рецепты / Задачи / Финансы)
- [x] Согласование визуального стиля с владельцем (итерация по фидбеку)

## Фаза 0 — Фундамент, CI/CD, Движок Тем, Иконки ✅
- [x] Структура проекта: Gradle Kotlin DSL, Version Catalog, wrapper (Gradle 9.7.1)
- [x] `README.md`, `ROADMAP.md`, `ARCHITECTURE.md`, `CHANGELOG.md`, `.gitignore`, `LICENSE`
- [x] `docs/SETUP.md` — Firebase-проект, Auth/Firestore/FCM, GitHub Secrets
- [x] CI: `android-ci.yml` (сборка + unit-тесты + artifact APK)
- [x] CD: `release.yml` (тег `v*` → подписанный APK → GitHub Release с заметками из CHANGELOG)
- [x] Dual Theme Engine: Light / Dark / System / AMOLED + 8 палитр + Color Picker (OKLab-генератор схем)
- [x] Тумблер «Стиль Nothing OS (Дизайн любимой)» + dot-matrix типографика (Handjet)
- [x] `AppIconManager`: авто-смена иконки (Light/Dark/Nothing) + ручной выбор из 4
- [x] `DuoScreenContainer`: cozy-фоны с тумблером и ползунком прозрачности 0–20%
- [x] Навигация BottomBar + экраны: Главная, Настройки, Внешний вид, Иконка, Устройства, Аккаунт
- [x] Firebase Auth (email/password) + `families/{familyId}/members/{userId}` + мульти-девайс `devices[]`
- [x] Состояния Loading / Empty / Error на всех экранах, русский UI, хаптики, Offline-first

## Фаза 1 — Дашборд «Сегодня» 🔜
- [ ] Карточки дня: статус партнёра, задачи, ужин, посылки, промокоды, даты, финансы
- [ ] Умный буфер обмена (ссылка/промокод в 1 тап), pull-to-refresh, анимации

## Фаза 2 — Задачи (TickTick-style) 🔜
- [ ] Приоритеты, теги, подзадачи, повторения, ротация «Чья очередь», «Подпихнуть»
- [ ] Отметка выполнения → событие «✅ …» в Google Calendar (`CalendarContract`)

## Фаза 3 — Список покупок и Холодильник 🔜
- [ ] Realtime-синхронизация, отделы магазина, режим «В магазине», Live Update прогресс
- [ ] Автоподсказки из истории покупок, «Съешь меня скоро»

## Фаза 4 — Рецепты и Меню 🔜
- [ ] CRUD, импорт по ссылке (Jsoup + schema.org/Recipe), масштабирование порций
- [ ] «Приготовить» → недостающее в покупки, таймеры из шагов, меню на неделю

## Фаза 5 — Финансы, Чеки и ЖКХ 🔜
- [ ] Расходы 50/50 и custom ratio, баланс пары, месячная сводка
- [ ] Сканер QR чеков ФНС (ML Kit, `t=...&s=...`), ЖКХ-платежи, показания счётчиков

## Фаза 6 — Статусы и экосистема Nothing 🔜
- [ ] Быстрые статусы + ETA + Live Updates на локскрине, заряд батареи, тихие часы
- [ ] Единый Glance-виджет 4x2/4x3 с 4 вкладками и 2 скинами (`home_screen|keyguard`)
- [ ] TileService: скриншот QR, статус, быстрый добавление, QR ПВЗ
- [ ] Essential Key: DuoHardwareKeyService (KeyCode + Window Interceptor)

## Фаза 7 — Авто-парсер промокодов 🔜
- [ ] NotificationListenerService + SMS, RegEx-парсинг, дедупликация по `shop+code`, пуш за 24ч

## Фаза 8 — Посылки и ПВЗ 🔜
- [ ] QR/штрихкод из скриншота/поделиться, 3-значный код WB, дедлайн хранения, пуш «уедет завтра»
- [ ] Полноэкранный офлайн-показ кода с яркостью 100%

## Фаза 9 — Вики, Аптечка, ТО дома, Радар дат 🔜
- [ ] Шпаргалки + QR гостевого Wi-Fi, сроки лекарств, трекер расходников, обратные отсчёты

## Фаза 10 — Сортировщик ссылок и голосовой ввод 🔜
- [ ] `Intent.ACTION_SEND` → категория с OG-превью; SpeechRecognizer → Gemini Flash → Продукты/Задачи/Расходы

## Фаза 11 — Полировка и релиз v1.0.0 🔜
- [ ] Экспорт/импорт бэкапа JSON, авто-обновление через GitHub Releases API
- [ ] Unit-тесты, финальный README
