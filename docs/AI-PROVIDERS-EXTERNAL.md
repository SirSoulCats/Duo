# Внешние ИИ-провайдеры для Duo — ОТЛОЖЕНО (справка)

> **Статус:** 24.12.2026 владелец решил **уйти от сторонних агентов** и сделать
> локальный rule-based парсер основным путём. Ниже — исследование провайдеров
> **сохранено как справка** на будущее. Код по ним **не пишем**, пока не принято
> обратного решения.
>
> Основной план — `docs/AI-PROVIDER.md` (локальный парсер).

---

## 1. Почему официальный Gemini из РФ не подходит

- РФ нет в списке регионов Gemini API / AI Studio → ключ из РФ недоступен
  (`400 User location is not supported`) [purpleschool.ru, 28.11.2026](https://purpleschool.ru/blog/gemini-api-v-rossii).
- VPN не меняет страну аккаунта (Google Play country) → 403, риск бана аккаунта;
  с авг.2026 перестал работать и через VPN [ailist.ru, 17.11.2026](https://ailist.ru/kak-polzovatsya-gemini-v-rossii),
  [ssdnodes.com, 21.11.2026](https://www.ssdnodes.com/learn/lang/ru/gemini-from-russia-what-works).
- Карты РФ не работают для Google Cloud billing → Vertex недоступен.
- «Бесплатные ключи Gemini из чатов» — чужие ключи, отзовут в любой момент → не брать.

---

## 2. GigaChat (Сбер) — бесплатен для физлица, НО отложен

- **Freemium для физлиц:** 365 млн токенов на 12 месяцев (250M Lite / 40M Pro /
  25M Max / 50M Ultra), обновляется раз в год; **карта НЕ нужна** для бесплатного
  лимита [infoclaw.ru, 24.08.2026](https://infoclaw.ru/neyroseti/gigachat/),
  [developers.sber.ru tariffs](https://developers.sber.ru/docs/ru/gigachat/tariffs/individual-tariffs).
- Регистрация через Сбер ID (российская SIM, 18+, резидент РФ), без VPN.
- Модели — семейство GigaChat (Сбер), архитектура **MoE**; флагман 3 Ultra —
  432 млрд параметров / 28 млрд активных, веса под MIT [vibecoderz, 25.09.2026](https://vibecoderz.ru/blog/gigachat-v-2026-godu-kakuyu-model-vybrat-ot-lite-do-35-ultra).
- **Function calling** есть у всех моделей, формат JSON Schema (как OpenAI)
  [developers.sber.ru functions](https://developers.sber.ru/docs/ru/gigachat/guides/functions/overview).
- ⚠️ **Коммерческое использование бесплатных токенов запрещено** [marktreview, 31.10.2026](https://marktreview.net/articles/gigachat-sber-tarify-2026).
  Duo — личное приложение, но при публичном релизе это надо учесть.
- ⚠️ **Подводные камни интеграции:** двухступенчатая авторизация (ключ → OAuth-токен
  на 30 мин, нужен refresh в приложении); формат function calling отличается от
  OpenAI — `functions`+`function_call`, ответ `arguments` — **объект, не строка**
  [habr, 26.11.2026](https://habr.com/ru/articles/1112158/); TLS через **НУЦ Минцифры**
  (нужно доверие к корню на Android); **1 поток** у физлица.

**Вывод:** технически лучший бесплатный кандидат, но решено НЕ подключать сейчас
(приоритет — локальный парсер, без карты и без зависимости от чужих сервисов).

---

## 3. YandexGPT (Yandex AI Studio) — токенный, карта нужна, ОТЛОЖЕН

- OpenAI-совместимый API (`https://ai.api.cloud.yandex.net/v1`), модель
  `gpt://<folder_id>/<model>`, инструменты через `tools`/`tool_calls`
  [unistory.app, 16.11.2026](https://unistory.app/ru/blog/yandexgpt-api/).
- **Нет постоянного бесплатного тарифа**; нужен платёжный аккаунт с картой РФ;
  стартовый грант ≥4000 ₽ на 60 дней (только при привязке карты сразу)
  [aipolezno.ru, 29.11.2026](https://aipolezno.ru/posts/yandex-ai-studio/).
- Цена токенов ~0,8 ₽/1000 (Pro 5.1); для простых задач — копейки, но карта нужна.

**Вывод:** не подходит под «не хочу платить/карту», отложен.

---

## 4. OpenRouter — ВЫБЫЛ из РФ

С 20.07.2026 API отвечает российским сетям `403 Access denied`; с 11.05.2026 не
принимает платежи от RU-аккаунтов [vc.ru/provod, 15.11.2026](https://vc.ru/provod/3245468-openrouter-ili-rossijskij-agregator-api-chto-vybrat-dlya-dostupa).
Не годится.

---

## 5. Эскиз реализации (если вернёмся)

- `OpenAiClient` (chat/completions, tools, tool_choice) → фасад `Ai` (роутер по
  настройке провайдера) → переключение call-site'ов `GeminiClient.callFunction` →
  `Ai.callFunction`. `GeminiClient` остаётся для Google-пути. Парсеры и `FunctionDecl`
  не меняются. Нюансы GigaChat (OAuth 30 мин, `function_call`, НУЦ-сертификат, 1 поток)
  и Yandex (folder_id в двух местах, Api-Key/Bearer) — проверять на живом ключе.
