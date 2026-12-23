# ИИ-провайдер для Duo из РФ — решение и настройка

> **Дата:** 23.12.2026. **Статус:** решение владельца принято, **код ещё НЕ написан** —
> реализация — следующий сеанс. Этот документ — зафиксированный план + пошаговая
> инструкция регистрации. Ничего собирать не нужно: когда код будет готов, вы просто
> впишете в Duo свои значения из раздела 6.

---

## 1. Решение владельца

**Путь В:** в Duo добавляется поддержка РФ-провайдера ИИ — **YandexGPT (Yandex AI Studio)**.
Приложение рассчитано на РФ-аудиторию, поэтому провайдер обязан работать из России
**без VPN на телефонах**. Официальный Google Gemini из РФ недоступен принципиально (см. раздел 2).

Реализация отложена на следующий сеанс; сейчас — только этот план и инструкция регистрации.

---

## 2. Почему официальный Gemini из РФ не подходит (проверенные факты)

- **России нет в списке регионов Gemini API / AI Studio.** Ключ из российского запроса
  получает ошибку `400 User location is not supported for the API use`
  [purpleschool.ru, 28.11.2026](https://purpleschool.ru/blog/gemini-api-v-rossii).
- **VPN не помогает и опасен.** Google определяет страну по **аккаунту** (страна Google Play,
  история платежей), а не по IP — VPN страну аккаунта не меняет; использование из
  неподдерживаемого региона = нарушение ToS → `403 Access Restricted` и риск **бана аккаунта
  Google**. С августа 2026 у части российских пользователей Gemini перестал работать и через VPN
  [ailist.ru, 17.11.2026](https://ailist.ru/kak-polzovatsya-gemini-v-rossii),
  [ssdnodes.com, 21.11.2026](https://www.ssdnodes.com/learn/lang/ru/gemini-from-russia-what-works).
- **Карты РФ не работают для Google Cloud billing** → обходной путь (Vertex / «Gemini Enterprise»)
  тоже упирается в оплату [purpleschool.ru](https://purpleschool.ru/blog/gemini-api-v-rossii).
- **«Бесплатные ключи Gemini из чатов/форумов»** — это чужие ключи: их владелец отзовёт в любой
  момент, а кто реально видит ваши запросы — неизвестно. **Не брать.**

---

## 3. Сравнение кандидатов

| Провайдер | Доступ из РФ | Оплата | Протокол | Решение |
|---|---|---|---|---|
| **Gemini (официальный Google)** | ❌ РФ нет в регионах, VPN не спасает, риск бана | — | `generativelanguage.googleapis.com` | не годится |
| **OpenRouter** | ❌ **выбыл:** с 20.07.2026 API отвечает RU-сетям `403 Access denied`, с 11.05.2026 не принимает платежи от RU-аккаунтов [vc.ru/provod, 15.11.2026](https://vc.ru/provod/3245468-openrouter-ili-rossijskij-agregator-api-chto-vybrat-dlya-dostupa) | посредник ($-крипта/чужая карта) | OpenAI-совместимый | **исключён** |
| **YandexGPT (Yandex AI Studio)** | ✅ без VPN, данные в РФ (152-ФЗ) | карта РФ, токенная, стартовый грант | **OpenAI-совместимый** | **✅ выбран** |
| **GigaChat (Sber)** | ✅ РФ | рубли | OpenAI-совместимый (проверить tools) | запасной (позже) |
| **Посредник с Gemini-совместимым API** | ✅ (он за рубежом) | рубли/СБП | OpenAI-совместимый | fallback, если Yandex не зайдёт |

---

## 4. Почему YandexGPT

- **Доступен из РФ без VPN**, данные остаются в РФ (152-ФЗ), оплата картой РФ
  [официальная документация AI Studio](https://aistudio.yandex.ru/ru/docs/ai-studio/quickstart/).
- **OpenAI-совместимый API:** тот же `base_url` + `/v1/chat/completions`, модель задаётся как
  `gpt://<folder_id>/<model>`, инструменты — стандартные `tools`/`tool_calls`
  [unistory.app, 16.11.2026](https://unistory.app/ru/blog/yandexgpt-api/).
- **Function calling поддержан** (заметно улучшен в 5-м поколении) — это ключевое: наши схемы
  `FunctionDecl` в Duo — это чистый JSON Schema, он **1-в-1 совпадает** с форматом OpenAI `tools`,
  поэтому миграция сводится к смене «транспорта», а не переписыванию логики
  [GitHub Issue #129, 07.12.2026](https://github.com/WorldOfPets/freeProxyOpenAiCompatibility/issues/129).
- **Цена:** токенная, на наш тип запросов (короткий разбор задач/покупок/ссылок) — копейки;
  при привязке карты даётся стартовый грант.

---

## 5. План реализации (код — следующий сеанс)

### 5.1 Что меняется в коде

| # | Слой | Что |
|---|---|---|
| 1 | **`OpenAiClient`** (новый, ~120 строк) | POST `/v1/chat/completions`, `tools` из `FunctionDecl`, `tool_choice` (аналог нашего `mode=ANY`), парсинг `message.tool_calls[0].function.arguments`, retry×2 → `null` (как сейчас). Заголовок: `Bearer` **или** `Api-Key` (настраивается). |
| 2 | **Фасад `Ai`** | роутер по настройке провайдера (Google / Yandex / Другой); `GeminiClient` остаётся как есть для Google-пути. |
| 3 | **Call-site'ы (~6)** | только замена `GeminiClient.callFunction` → `Ai.callFunction` (QuickAction ×2, Finance, Kitchen, Tasks, LinkSorter) — логика не трогается. |
| 4 | **Настройки** (`LocalStatePreferences` + `PermissionsScreen`) | блок «ИИ-провайдер»: пресет **Google / YandexGPT / Другой**; поля «Модель» и «Адрес API» (подставляются пресетом), плюс новое поле «ID каталога» для Yandex; ключ — уже существующее поле в `SecureKeyStore`. |
| 5 | **Тесты (+10–15)** | парсинг `tool_calls`, ошибки→`null`, роутинг, JSON-схема `FunctionDecl` проходит в `tools` как есть; существующие 270+ тестов не трогаются. |
| 6 | **Доки** | этот файл, `PRIVACY.md` (раздел Gemini → «ИИ-провайдер»), `CHANGELOG.md`. |

**Не меняется:** `FunctionDecl`, все парсеры, `plain()`-фолбэк, `SecureKeyStore`, внешний вид
экранов (кроме нового блока настроек).

### 5.2 Критичные нюансы Yandex (проверить на живом ключе)

- **`folder_id` используется в ДВУХ местах сразу:** в URI модели `gpt://<folder_id>/...` **и** в
  заголовке `OpenAI-Project: <folder_id>`. Несовпадение → `400 Specified folder ID does not match`
  [unistory.app, 16.11.2026](https://unistory.app/ru/blog/yandexgpt-api/).
- **Авторизация — два рабочих варианта:** `Authorization: Api-Key <ключ>` (+ `OpenAI-Project`) **или**
  OpenAI-SDK-стиль `Authorization: Bearer <ключ>` (+ `OpenAI-Project`). Оба работают
  [aistudio.yandex.ru quickstart](https://aistudio.yandex.ru/ru/docs/ai-studio/quickstart/);
  сделать тип заголовка **настраиваемым** в Duo, чтобы при необходимости переключить.
- **Модели текущего каталога** (отключённые ≤15.11.2026 исключены): `yandexgpt-5.1`, `yandexgpt-5`,
  `aliceai-llm`, `aliceai-llm-flash` (+ открытые, напр. `qwen3.6-35b-a3b`)
  [GitHub #129](https://github.com/WorldOfPets/freeProxyOpenAiCompatibility/issues/129).
  **YandexGPT Lite 5 отключён 15.11.2026.** Рекомендую `yandexgpt-5.1` для качества парсинга.
- **Базовый URL:** `https://ai.api.cloud.yandex.net/v1` (текущий для AI Studio; старый
  `llm.api.cloud.yandex.net` — это legacy Foundation Models)
  [aistudio.yandex.ru/qa](https://aistudio.yandex.ru/ru/docs/ai-studio/qa/). Если `ai.api` не
  отвечает — попробовать `llm.api`.
- **Логирование запросов Yandex включено по умолчанию**; отключить заголовком
  `x-data-logging-enabled: false` — добавить в клиент для приватности
  [unistory.app](https://unistory.app/ru/blog/yandexgpt-api/).
- **Коды ошибок:** `401` — плохой/просроченный ключ; `403` — нет роли `ai.languageModels.user` или
  ключ от другого каталога; `400` — несовпадение folder; `quota exceeded` — поднять квоту.

### 5.3 Страховки (уже есть в коде)

`GeminiClient` делает 2 попытки и при неудаче возвращает `null`, after чего включается формальный
`plain()`-парсер. Yandex «не гарантирует вызова функции даже при `tools`», поэтому ровно поэтому у
нас 2 попытки + фолбэк: **без ИИ функции не ломаются — просто работают по-старому.**

---

## 6. Пошаговая регистрация Yandex AI Studio (РФ, без технических знаний)

> Всё делается в браузере на компьютере или телефоне. Займёт ~10 минут. Значения — ваши личные,
> их нужно будет вписать в Duo (раздел 7), когда выйдет версия с провайдером.

### Шаг 1. Вход и организация
1. Откройте **https://aistudio.yandex.ru/** и войдите через свой Яндекс ID.
2. При первом входе система попросит **название организации** и **облака** — введите любые
   (например, «Duo» и «Duo») → нажмите **«Открыть AI Studio»**.

### Шаг 2. Платёжный аккаунт (карта РФ)
1. В правом верхнем углу нажмите **«Привязать платёжный аккаунт»**.
2. **«Добавить карту»** → впишите карту российского банка (16 цифр, срок, CVV) → **«Привязать»**.
3. Дождитесь статуса **ACTIVE** или **TRIAL_ACTIVE**. Обычно сразу даётся стартовый грант.
   > Без привязки карты production-квоты не откроются, но на наши короткие запросы хватает
   > trial/гранта. Карта нужна, чтобы включить тарификацию — списания будут копеечными.

### Шаг 3. API-ключ (секрет — показывается ОДИН раз!)
1. Кнопка **«Создать API-ключ»** вверху справа → выберите срок **«Бессрочно»** → **«Создать»**.
2. **Скопируйте секретный ключ сразу** — после закрытия окна он больше не показывается.
   Yandex сам создаст сервисный аккаунт с нужными ролями (`ai.editor` и др.).
3. Сохраните ключ в надёжном месте (он пойдёт в Duo). Никому не передавайте.

### Шаг 4. ID каталога (`folder_id`)
- Наведите курсор на **имя каталога** вверху экрана → скопируйте ID (обычно начинается с `b1g...`).
- Или возьмите из адресной строки: `https://aistudio.yandex.ru/platform/folders/<здесь_ID>`.

### Шаг 5. (когда выйдет версия с провайдером) Ввод в Duo
- *Настройки → Разрешения и фон → ИИ-провайдер* = **«YandexGPT»**.
- **API-ключ:** вставить из Шага 3.
- **ID каталога:** вставить из Шага 4.
- **Модель:** `yandexgpt-5.1` (рекомендуется).

---

## 7. Что впишется в Duo (поля настроек, будущая версия)

| Поле | Значение | Откуда |
|---|---|---|
| ИИ-провайдер (пресет) | `YandexGPT` / `Google` / `Другой` | выбор в приложении |
| API-ключ | `<секрет из Шага 3>` | `SecureKeyStore` (уже есть) |
| ID каталога (`folder_id`) | `b1g...` из Шага 4 | новое поле DataStore |
| Модель | `yandexgpt-5.1` | подставляется пресетом |
| Адрес API | `https://ai.api.cloud.yandex.net/v1` | подставляется пресетом |
| Тип заголовка | `Api-Key` (или `Bearer`) | подставляется пресетом |

Для пресета **Google** адрес и модель остаются как сейчас
(`generativelanguage.googleapis.com`, `gemini-3.5-flash-lite`) — ничего не ломается для тех,
у кого уже есть ключ за рубежом.

---

## 8. Статус и следующие шаги

- **Сейчас:** только этот документ + инструкция регистрации. Код не трогался.
- **Следующий сеанс (реализация):** код по разделу 5 → 1 PR → CI → merge; затем вы вводите
  ключ/`folder_id` (раздел 6) и проверяете все ИИ-функции на реальных данных.
- **Опционально (позже):** GigaChat вторым провайдером + fallback-цепочка, если Yandex покажет
  слабое качество на каких-то задачах.

---

## Источники (открыты 23.12.2026)

**Ограничения Gemini в РФ:**
- purpleschool.ru — Gemini API в России (28.11.2026): https://purpleschool.ru/blog/gemini-api-v-rossii
- ailist.ru — как пользоваться Gemini в России (17.11.2026): https://ailist.ru/kak-polzovatsya-gemini-v-rossii
- ssdnodes.com — Gemini из России (21.11.2026): https://www.ssdnodes.com/learn/lang/ru/gemini-from-russia-what-works

**OpenRouter выбыл из РФ:**
- vc.ru/provod (15.11.2026): https://vc.ru/provod/3245468-openrouter-ili-rossijskij-agregator-api-chto-vybrat-dlya-dostupa
- vc.ru/services (04.12.2026): https://vc.ru/services/3299309-kak-popolnit-openrouter-iz-rossii

**Yandex AI Studio (выбранный провайдер):**
- Официальный быстрый старт: https://aistudio.yandex.ru/ru/docs/ai-studio/quickstart/
- Создание API-ключа: https://aistudio.yandex.ru/docs/en/ai-studio/operations/get-api-key.html
- Вопросы и ответы (endpoint, ошибки): https://aistudio.yandex.ru/ru/docs/ai-studio/qa/
- unistory.app — YandexGPT API: ключ, тарифы, первый запрос (16.11.2026): https://unistory.app/ru/blog/yandexgpt-api/
- GitHub Issue #129 — провайдер YandexGPT (07.12.2026): https://github.com/WorldOfPets/freeProxyOpenAiCompatibility/issues/129
- mayai.ru — YandexGPT и AI Studio для бизнеса (27.05.2026): https://mayai.ru/yandexgpt-ai-studio-gayd-biznes/
