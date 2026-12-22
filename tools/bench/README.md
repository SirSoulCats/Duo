# tools/bench — стресс-тесты и бенчмары чисто-JVM ядра Duo

Харнесс из аудита 22.12.2026 (`docs/AUDIT-2026-12-22.md`, §2). **В CI не гоняется** —
замеры CPU чувствительны к железу; назначение — воспроизводимо перепроверить парсеры
и поймать катастрофический ReDoS/регрессию вручную.

## Что внутри

| Файл | Назначение |
|---|---|
| `StressHarness.kt` | main: 15 golden-проверок + бенчмарки + ReDoS-проба |
| `stubs.kt` | мини-стабы `android.content.*` (ClipboardManager и пр.) |
| `firestore_stubs.kt` | стабы `@DocumentId` / `@Exclude` |
| `prefs_repo_stubs.kt`, `repo_stub.kt` | стабы DataStore- и repo-типов для `LinkSorter` |
| `orgjson.kt` | API-совместимый шим `org.json` (полный stleary/JSON-java в песочнице недоступен; на Android — AOSP org.json того же ручного класса) |

## Тулчейн (песочница без Maven/Google-хостов)

```bash
# 1) Kotlin-компилятор (официальный пакет JetBrains) и JRE:
npm install kotlin-compiler@2.5.0
python3 -m venv venv && venv/bin/pip install jdk4py   # даёт JAVA_HOME

# 2) Компиляция (путь M — корень пакета app.duo.home):
export JAVA_HOME=$(venv/bin/python -c 'import jdk4py; print(jdk4py.JAVA_HOME)')
M=app/src/main/java/app/duo/home
./node_modules/kotlin-compiler/bin/kotlinc \
  -cp node_modules/kotlin-compiler/lib/kotlinx-coroutines-core-jvm.jar \
  -include-runtime -d bench.jar \
  tools/bench/*.kt \
  $M/core/ai/GeminiClient.kt $M/core/ai/VoiceTaskParser.kt $M/core/ai/LinkSorter.kt \
  $M/core/util/SmartClipboard.kt $M/core/util/Dates.kt $M/core/util/InviteCodes.kt \
  $M/core/parcel/ParcelParser.kt \
  $M/data/model/HomeModels.kt $M/data/model/RecipeTags.kt $M/data/model/FinanceModels.kt

# 3) Прогон:
java -Dfile.encoding=UTF-8 \
  -cp bench.jar:node_modules/kotlin-compiler/lib/kotlinx-coroutines-core-jvm.jar \
  StressHarnessKt
```

## Результаты эталонного прогона (22.12.2026, JRE 25, JIT×3 warmup)

```
VoiceTaskParser.parse        1 746 ns/op   (150k)
GeminiClient.parseEnvelope   1 165 ns/op   (200k); 1 МБ payload = 5 мс
LinkSorter.parseCategory       318 ns/op   (200k)
SmartClipboard.analyze      19 037 ns/op   (150k)  ← самый тяжёлый
ParcelParser.parse          13 487 ns/op   (100k)
InviteCodes.generate            8 ns/op   (2M)
ReDoS worst-case: 12.4 мс на входе 1 809 симв. (порог тревоги 50 мс)
ИТОГ: OK (0 падений)
```

Ожидаемый вывод при поломке: `FAIL assert: ...` и код выхода 1.
