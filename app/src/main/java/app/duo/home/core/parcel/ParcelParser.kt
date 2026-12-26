package app.duo.home.core.parcel

import app.duo.home.core.util.Dates
import app.duo.home.core.util.SmartClipboard
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Разобранный текст из СМС/уведомления ПВЗ. */
data class ParsedParcel(
    val track: String = "",
    val shop: String = "",
    val pickupCode: String = "",
    val address: String = "",
    val storageDeadline: Long? = null,
    /** Прибыла/ждёт в пункте выдачи → статус «забрать». */
    val arrival: Boolean = false,
)

/**
 * Парсер посылок из СМС и уведомлений. Чистый, без Android-зависимостей.
 *
 * Трек-номера: индексы Почты России (`AB123456789RU`), 13-значные (новый СДЭК и др.),
 * 10-значные — только при явном упоминании перевозчика (иначе это могут быть
 * номер телефона или заказа). С 25.12.2026 (решение владельца): 13 цифр признаются треком
 * только с посылочным контекстом рядом — голое число из пуша (id приложения RuStore, номер
 * заказа) посылку не создаёт; «прибытие» — только сильные фразы («доступна к выдаче»,
 * «готова к получению»), а голое «доступно» («обновление доступно») — нет; промо-тексты
 * («скидка», «промокод») без трека посылкой не считаются. Код получения — только с контекстом
 * пункта выдачи, чтобы банковские СМС с кодами не создавали посылок.
 */
object ParcelParser {

    private val rnTrack = Regex("""\b([A-Z]{2}\d{9}[A-Z]{2})\b""")
    private val digit13 = Regex("""\b(\d{13})\b""")
    private val cdek10 = Regex("""\b(\d{10})\b""")
    private val carrierHint = Regex(
        """сдэк|cdek|boxberry|боксберри|почта\s*росси|яндекс|посылк|трек|отслеж""",
    )
    private val qualifiedCode = Regex(
        """код\s+(?:получения|доступа|для\s+получения|из\s+ячейки)\s*[:№]?\s*(\d{4,8})""",
    )
    private val bareCode = Regex("""код\s*[:№]\s*(\d{4,8})""")
    private val parcelContext = Regex("""посылк|пвз|пункт|забир|ячейк|получени|трек|доставк""")
    /** Сильный контекст именно пункта выдачи — для «голого» кода («код: 1234»). */
    private val pickupContext = Regex("""пвз|пункт\s+(?:выдачи|самовывоза)|ячейк|постамат|самовывоз""")
    /** Промо-шум: без трека такие тексты посылкой не считаем (25.12.2026). */
    private val promoNoise = Regex("""промокод|скидк|акци|распродаж|купон""")
    private val addressLine = Regex("""(?:адрес[а-яё]*|пункт\s*выдачи|пвз)\s*[:\-]\s*([^\n]{5,160})""")
    private val arrivalHint = Regex(
        """прибыл|забирай|можете\s+забрать|готов(?:а|о|ы)?\s+к\s+(?:выдаче|получению|забору)|""" +
            """доступ(?:ен|на|но)\s+к\s+(?:выдаче|получению|забору)|жд[её]т\s+вас|в\s+пункте\s+выдачи""",
    )

    /**
     * Разбор текста. `null` — посылочного сигнала нет (трек, код, адрес или прибытие;
     * один лишь срок хранения посылкой не считается).
     */
    fun parse(text: String, fallbackShop: String = "", today: LocalDate = LocalDate.now()): ParsedParcel? {
        val t = text.trim().take(app.duo.home.core.util.TextLimits.INPUT_MAX)
        if (t.isEmpty()) return null
        val low = t.lowercase()

        val context = parcelContext.containsMatchIn(low)
        val track = rnTrack.find(t.uppercase())?.groupValues?.get(1)
            // 13 цифр без посылочного контекста — id/номер заказа, не трек (25.12.2026).
            ?: digit13.find(t)?.groupValues?.get(1)?.takeIf { context }
            ?: carrierHint.find(low)?.let { cdek10.find(t)?.groupValues?.get(1) }

        val code = qualifiedCode.find(low)?.groupValues?.get(1)
            ?: bareCode.find(low)?.groupValues?.get(1)?.takeIf { pickupContext.containsMatchIn(low) }

        val address = addressLine.find(low)?.let { m ->
            // диапазон берём из исходного текста — регистр адреса сохраняем;
            // обрезку по « хранить/ забрать» ищем в нижнем регистре (позиции совпадают).
            val range = m.groups[1]!!.range
            val raw = t.substring(range)
            val lowRaw = low.substring(range)
            val cut = listOf(" хранить", " забрать", " получен", " ждёт").map { lowRaw.indexOf(it) }
                .filter { it > 0 }.minOrNull() ?: -1
            raw.take(if (cut > 0) cut else raw.length)
                .trimEnd('.', ',', ';')
                .trim()
        }.orEmpty().takeIf { it.length >= 5 } ?: ""

        // allowPast: просроченный срок хранения в ПВЗ — тоже сигнал, а не «истекло, молчим».
        val deadline = SmartClipboard.extractExpiry(t, today, allowPast = true)
        val arrival = arrivalHint.containsMatchIn(low)

        // Промо без трека («скидка 30%, код: …, адрес ПВЗ…») посылкой не считаем.
        if (promoNoise.containsMatchIn(low) && track == null) return null
        // Один лишь адрес/«доступно» больше не сигнал: нужен трек, код или прибытие.
        if (track == null && code.isNullOrBlank() && !arrival) return null
        return ParsedParcel(
            track = track.orEmpty(),
            shop = fallbackShop,
            pickupCode = code.orEmpty(),
            address = address,
            storageDeadline = deadline,
            arrival = arrival,
        )
    }

    /** Свежее окно слияния QR ↔ СМС: активна, создана не раньше 72 ч назад. */
    const val MERGE_WINDOW_MS = 72L * 60 * 60 * 1000

    /**
     * Существующая запись под это сообщение: совпадение по трек-номеру (без регистра)
     * или по коду получения при совместимом адресе. Чистый предикат коллектора (B2).
     */
    fun findMatch(
        existing: List<app.duo.home.data.model.Parcel>,
        parsed: ParsedParcel,
    ): app.duo.home.data.model.Parcel? =
        existing.firstOrNull { p ->
            (parsed.track.isNotBlank() && p.barcodeValue.equals(parsed.track, ignoreCase = true)) ||
                (parsed.pickupCode.isNotBlank() && p.pickupCodeDigits == parsed.pickupCode &&
                    (parsed.address.isBlank() || p.pickupAddress.isBlank() || p.pickupAddress == parsed.address))
        }

    /**
     * СМС/уведомление пришло ПОСЛЕ QR (запись уже есть с QR-кодом, но без адреса):
     * свежая активная запись с QR-кодом и незаполненным адресом — та, в которую
     * дописываем поля сообщения, а не новая посылка.
     */
    fun findForwardTarget(existing: List<app.duo.home.data.model.Parcel>, parsed: ParsedParcel, now: Long): app.duo.home.data.model.Parcel? {
        if (parsed.track.isNotBlank()) return null
        return existing.filter { p ->
            p.status != "забрано" &&
                now - p.createdAt in 0..MERGE_WINDOW_MS &&
                p.barcodeValue.isNotBlank() &&
                p.pickupAddress.isBlank() &&
                (parsed.shop.isBlank() || p.shop.isBlank() || p.shop == parsed.shop)
        }.maxByOrNull { it.createdAt }
    }

    /**
     * QR пришёл ПОСЛЕ СМС (запись без трека, поля из сообщения уже стоят):
     * свежая активная запись без трека — та, в которую дописываем QR и снимок.
     */
    fun findReverseTarget(existing: List<app.duo.home.data.model.Parcel>, now: Long): app.duo.home.data.model.Parcel? =
        existing.filter { p ->
            p.status != "забрано" && now - p.createdAt in 0..MERGE_WINDOW_MS && p.barcodeValue.isBlank()
        }.maxByOrNull { it.createdAt }

    /**
     * Напоминания о сроке хранения в ПВЗ: сегодня последний день или уже просрочено
     * (пара: посылка, сколько дней осталось — ≤ 0). Забранные не напоминают.
     */
    fun storageReminders(parcels: List<app.duo.home.data.model.Parcel>, today: LocalDate): List<Pair<app.duo.home.data.model.Parcel, Long>> =
        parcels.mapNotNull { p ->
            val deadline = p.storageDeadline ?: return@mapNotNull null
            if (p.status == "забрано") return@mapNotNull null
            val days = ChronoUnit.DAYS.between(today, Dates.epochMillisToLocalDate(deadline))
            if (days <= 0) p to days else null
        }
}
