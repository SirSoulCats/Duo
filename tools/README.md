# tools/ — вспомогательные скрипты

Не участвуют в сборке приложения; запускаются вручную.

| Файл | Что делает |
|---|---|
| `gen_icons.py` | генератор adaptive-иконок, PNG-концептов и `AnimalFigures.kt` |
| `gen_nothing_icons.py` | генератор Nothing/зверо-иконок и `docs/design/*_sheet.png` |
| `recipe_catalog.py`, `recipe_catalog_extra.py`, `recipe_prompts.json` | данные и генераторы встроенного каталога рецептов |
| `bench_scroll.sh`, `bench_start.sh` | adb-инструменты macrobenchmark (скролл-цикл, сборка+запуск) |
| `bench/` | JVM-харнесс микробенчмарков парсеров (парсинг СМС/буфера/ссылок, ReDoS-проба) — запускается на kotlin-compiler + JDK, **не** в CI; команды и эталонные цифры — в [`bench/README.md`](bench/README.md) |
