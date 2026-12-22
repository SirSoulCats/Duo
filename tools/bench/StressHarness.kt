import app.duo.home.core.ai.GeminiClient
import app.duo.home.core.ai.LinkSorter
import app.duo.home.core.ai.VoiceTaskParser
import app.duo.home.core.parcel.ParcelParser
import app.duo.home.core.util.Dates
import app.duo.home.core.util.InviteCodes
import app.duo.home.core.util.SmartClipboard
import java.time.LocalDate
import kotlin.system.exitProcess

// Стресс-тесты и бенчмарки чисто-JVM ядра Duo (собрано в песочнице: kotlinc 2.5.0 + JRE 25).
// Замеры CPU-пути парсеров; сеть/Compose/GPU не трогаем.

private var failures = 0

private fun check(name: String, cond: Boolean) {
    if (!cond) { failures++; println("  FAIL assert: $name") }
}

private fun bench(name: String, iters: Int, block: (Int) -> Unit) {
    val warm = iters / 5 + 1
    repeat(3) { block(-warm) }                     // прогрев JIT
    val t0 = System.nanoTime()
    block(iters)
    val elapsed = System.nanoTime() - t0
    val nsOp = elapsed.toDouble() / iters
    println("  %-46s %,d ops  %10.1f ns/op  %,d ops/s".format(name, iters, nsOp, (1_000_000_000.0 / nsOp).toLong()))
}

private fun main() {
    val today = LocalDate.of(2026, 12, 22)

    println("== 1. Корректность (golden) ==")
    // VoiceTaskParser
    VoiceTaskParser.parse("TITLE: Купить корм коту\nDUE: 2026-12-13")?.let {
        check("voice title", it.title == "Купить корм коту"); check("voice due", it.dueIso == "2026-12-13")
    } ?: run { check("voice parse non-null", false) }
    check("voice dash due", VoiceTaskParser.parse("TITLE: Позвонить маме\nDUE: -")?.dueIso == null)
    check("voice bad date", VoiceTaskParser.parse("TITLE: Убраться\nDUE: завтра")?.title == "Убраться")
    check("voice garbage null", VoiceTaskParser.parse("просто текст") == null)
    // GeminiClient envelope
    check("envelope ok", GeminiClient.parseEnvelope("""{"candidates":[{"content":{"parts":[{"text":"покупка"}]}}]}""") == "покупка")
    check("envelope 429", GeminiClient.parseEnvelope("""{"error":{"code":429,"message":"quota"}}""") == null)
    check("envelope empty", GeminiClient.parseEnvelope("""{"candidates":[]}""") == null)
    check("envelope not-json", GeminiClient.parseEnvelope("garbage {{") == null)
    // LinkSorter
    check("cat exact", LinkSorter.parseCategory("покупка") == "покупка")
    check("cat prefixed", LinkSorter.parseCategory("  Рецепт. ") == "рецепт")
    check("cat garbage", LinkSorter.parseCategory("нет такой категории вообще, спасибо") == null)
    // InviteCodes
    val code = InviteCodes.generate()
    check("invite code valid", InviteCodes.isValidCode(code))
    val payload = InviteCodes.buildQrPayload("fam123", code)
    check("invite roundtrip", InviteCodes.parseQrPayload(payload)?.let { it.familyId == "fam123" && it.code == code } == true)
    check("invite foreign null", InviteCodes.parseQrPayload("https://evil.tld/x?family=a&code=1234") == null)
    // SmartClipboard
    val promo = SmartClipboard.analyze("Ozon: скидка 15% на первый заказ, промокод SALE2026 до 31.12.2026", today)
    check("clipboard promo non-null", promo != null)
    val link = SmartClipboard.analyze("https://www.ozon.ru/product/123456789/", today)
    check("clipboard link non-null", link != null)
    check("clipboard plain null", SmartClipboard.analyze("привет, ты уже поел?", today) == null)
    // ParcelParser
    val parcelSms = "СДЭК: посылка прибыла в пункт выдачи, код выдачи 4821, хранение до 25.12, ул. Ленина 15"
    val parsedParcel = ParcelParser.parse(parcelSms, today = today)
    println("  info: parcel sample -> $parsedParcel")
    check("parcel sample parsed", parsedParcel != null)
    check("parcel garbage null", ParcelParser.parse("привет, как дела? ок", today = today) == null)
    // Dates
    check("dates roundtrip", Dates.fromIso(Dates.toIso(today)) == today)
    if (failures > 0) { println("ASSERTS FAILED: $failures"); exitProcess(1) }
    println("  все golden-проверки пройдены")

    println("== 2. Throughput-бенчмарки (JIT прогрет) ==")
    val voices = listOf(
        "TITLE: Купить корм коту\nDUE: 2026-12-13",
        "TITLE: Убраться в квартире\nDUE: -",
        "TITLE: Позвонить маме\nDUE: завтра",
        "мусор без структуры и вообще не задача",
        "TITLE: Сделать отчёт\nDUE: 2026-13-45",
    )
    bench("VoiceTaskParser.parse (смесь)", 150_000) { n ->
        var sink = 0
        val cnt = if (n < 0) -n else n
        repeat(cnt) { sink += (VoiceTaskParser.parse(voices[it % voices.size])?.title?.length ?: 0) }
        if (sink == Int.MIN_VALUE) println(sink)
    }
    bench("VoiceTaskParser.prompt", 100_000) { n ->
        var sink = 0
        val cnt = if (n < 0) -n else n
        repeat(cnt) { sink += VoiceTaskParser.prompt("купить корм завтра и позвонить маме").length }
        if (sink == Int.MIN_VALUE) println(sink)
    }

    val envelope = """{"candidates":[{"content":{"parts":[{"text":"покупка"}]}}],"usageMetadata":{"promptTokenCount":63,"candidatesTokenCount":3}}"""
    val errEnvelope = """{"error":{"code":429,"message":"quota exceeded for gemini-3.5-flash-lite"}}"""
    bench("GeminiClient.parseEnvelope (ok)", 200_000) { n ->
        var sink = 0
        val cnt = if (n < 0) -n else n
        repeat(cnt) { sink += (GeminiClient.parseEnvelope(envelope)?.length ?: 0) }
        if (sink == Int.MIN_VALUE) println(sink)
    }
    bench("GeminiClient.parseEnvelope (error-path)", 50_000) { n ->
        var sink = 0
        val cnt = if (n < 0) -n else n
        repeat(cnt) { sink += (GeminiClient.parseEnvelope(errEnvelope)?.length ?: 0) }
        if (sink == Int.MIN_VALUE) println(sink)
    }
    // Стресс: один огромный payload (1 МБ) — худший случай входа
    val big = """{"candidates":[{"content":{"parts":[{"text":"""" + "x".repeat(1_000_000) + """"}]}}]}"""
    val tBig = System.nanoTime()
    GeminiClient.parseEnvelope(big)
    println("  envelope 1MB single parse: ${(System.nanoTime() - tBig) / 1_000_000} ms")

    val cats = listOf("покупка", "рецепт", "свидание", "мем", "другое", "Категория: мем!", "не понял вопрос, попробуйте ещё раз")
    val catAdversarial = "слово ".repeat(90) + "покупка"
    bench("LinkSorter.parseCategory (смесь)", 200_000) { n ->
        var sink = 0
        val cnt = if (n < 0) -n else n
        repeat(cnt) {
            val src = if (it % 16 == 0) catAdversarial else cats[it % cats.size]
            if (LinkSorter.parseCategory(src) != null) sink++
        }
        if (sink == Int.MIN_VALUE) println(sink)
    }
    bench("LinkSorter.prompt", 100_000) { n ->
        var sink = 0
        val cnt = if (n < 0) -n else n
        repeat(cnt) { sink += LinkSorter.prompt("https://ozon.ru/p/123456", "Корм для кота премиум 2 кг").length }
        if (sink == Int.MIN_VALUE) println(sink)
    }
    println("  prompt size (URL 26 + title 27): " + LinkSorter.prompt("https://ozon.ru/p/123456", "Корм для кота премиум 2 кг").length + " chars")

    val clipSamples = listOf(
        "Ozon: скидка 15% на первый заказ, промокод SALE2026 до 31.12.2026",
        "https://www.ozon.ru/product/123456789/?at=AbCdEfGhIjKlMnOpQrStUvWxYz",
        "https://lenta.ru/promo/SAVE20?utm_source=push&utm_campaign=winter2026&ref=abc123",
        "привет, ты уже поел? я пошёл за хлебом",
        "Wildberries: ваш заказ готов к выдаче, код 7788, до 27.12 в пункте выдачи на ул. Мира 3",
        "длинный текст ".repeat(150), // ~1950 символов — у верхней границы readText (2000)
    )
    bench("SmartClipboard.analyze (смесь)", 150_000) { n ->
        var sink = 0
        val cnt = if (n < 0) -n else n
        repeat(cnt) { if (SmartClipboard.analyze(clipSamples[it % clipSamples.size], today) != null) sink++ }
        if (sink == Int.MIN_VALUE) println(sink)
    }

    val parcelSamples = listOf(
        "СДЭК: посылка прибыла в пункт выдачи, код выдачи 4821, хранение до 25.12, ул. Ленина 15",
        "Почта России: отправление AB123456789RU доставлено в почтовое отделение 101000",
        "Ozon: заказ 987654321 передан в доставку, ожидайте курьера",
        "Спасибо за покупку! Ваш промокод NEXT10 действует до 31.12",
        "Ваш код подтверждения: 4455. Не сообщайте его никому.",
        "мусор без структуры, просто сообщение от друга",
    )
    bench("ParcelParser.parse (смесь)", 100_000) { n ->
        var sink = 0
        val cnt = if (n < 0) -n else n
        repeat(cnt) { if (ParcelParser.parse(parcelSamples[it % parcelSamples.size], today = today) != null) sink++ }
        if (sink == Int.MIN_VALUE) println(sink)
    }

    bench("InviteCodes.generate", 2_000_000) { n ->
        var sink = 0
        val cnt = if (n < 0) -n else n
        repeat(cnt) { sink += InviteCodes.generate().length }
        if (sink == Int.MIN_VALUE) println(sink)
    }
    val qrOk = InviteCodes.buildQrPayload("fam_ABC123", "4321")
    val qrBad = listOf("", "duo://join", "duo://join?code=1234", "http://x?family=a&code=12", null)
    bench("InviteCodes.parseQrPayload (смесь)", 200_000) { n ->
        var sink = 0
        val cnt = if (n < 0) -n else n
        repeat(cnt) {
            val src: String? = if (it % 8 == 0) qrOk else qrBad[it % qrBad.size]
            if (InviteCodes.parseQrPayload(src) != null) sink++
        }
        if (sink == Int.MIN_VALUE) println(sink)
    }

    bench("Dates.toIso+fromIso", 1_000_000) { n ->
        var sink = 0
        val cnt = if (n < 0) -n else n
        repeat(cnt) { sink += (Dates.fromIso(Dates.toIso(today))?.dayOfMonth ?: 0) }
        if (sink == Int.MIN_VALUE) println(sink)
    }

    println("== 3. ReDoS-проба: худшая латентность одного злого входа ==")
    val adversarial = listOf(
        "до 01/01/".repeat(250),                       // numericDate
        "скидка " + "9".repeat(1900) + " %",           // percentDiscount
        "₽ ".repeat(900) + "1",                         // рублёвые паттерны
        "https://x.tld/" + "a".repeat(1900),            // urlRegex
        ("промокод " + "AB123-".repeat(300)),           // bareCode/keyword
        "длинный текст ".repeat(150),
    )
    var maxNs = 0L; var worst = ""
    repeat(50) {
        adversarial.forEachIndexed { idx, s ->
            val t = System.nanoTime()
            SmartClipboard.analyze(s, today)
            val ns = System.nanoTime() - t
            if (ns > maxNs) { maxNs = ns; worst = "sample#$idx len=${s.length}" }
        }
    }
    println("  max single analyze: ${maxNs / 1_000_000.0} ms ($worst) — порог тревоги 50 ms")
    if (maxNs > 50_000_000) { failures++; println("  FAIL: возможный ReDoS") }

    val tParcelBad = System.nanoTime()
    repeat(10_000) { ParcelParser.parse("x".repeat(2000), today = today) }
    println("  parcel garbage flood 10k×2000 chars: ${(System.nanoTime() - tParcelBad) / 1_000_000} ms")

    println(if (failures == 0) "\nИТОГ: OK (0 падений)" else "\nИТОГ: FAILURES=$failures")
    if (failures > 0) exitProcess(1)
}
