package app.duo.home.data.model

import com.google.firebase.firestore.DocumentId
import app.duo.home.core.util.Dates
import com.google.firebase.firestore.Exclude
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

// ---------------------------------------------------------------------------
// Схема данных на все фазы. Модели объявлены заранее, чтобы структура Firestore
// и правила безопасности были стабильны с первого релиза.
// Все модели имеют значения по умолчанию — это требование Firestore для десериализации.
// ---------------------------------------------------------------------------

/**
 * Шаг задачи. С 0.8.4 подзадача умеет свой цикл и исполнителя: цикл сбрасывается лениво
 * при чтении ([TaskRepeats.resetCycles]) — НЕЗАВИСИМО от выполнения родительской задачи.
 */
data class Subtask(
    val title: String = "",
    val done: Boolean = false,
    /** Исполнитель шага: uid, "" — как у родителя (или «вместе»). */
    val assigneeUid: String = "",
    /** Цикл шага: none / daily / weekly / monthly / every:N[d|w|m] / days:1,3,5. */
    val repeatRule: String = "none",
    /** Ключ текущей эпохи цикла (ISO) — при его смене шаг сбрасывается. */
    val cycleKey: String = "",
    val doneByUid: String = "",
    val doneAt: Long? = null,
) {
    @get:Exclude
    val hasCycle: Boolean get() = repeatRule.isNotBlank() && repeatRule != "none"
}

/** Правила повторов задач и подзадач: разбор, следующая дата, ключ цикла. */
object TaskRepeats {
    private val WD = listOf("", "пн", "вт", "ср", "чт", "пт", "сб", "вс")

    /** «every:7d» → 7 to "d"; невалидное → 1 to "d". */
    fun parseEvery(rule: String): Pair<Int, String> {
        val body = rule.removePrefix("every:")
        val n = body.dropLast(1).toIntOrNull()?.coerceIn(1, 365) ?: 1
        val unit = body.lastOrNull()?.takeIf { it in "dwm" }?.toString() ?: "d"
        return n to unit
    }

    /** «days:1,3,5» → setOf(1, 3, 5) (1 = понедельник … 7 = воскресенье). */
    fun parseDays(rule: String): Set<Int> =
        rule.removePrefix("days:").split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.toSet()

    /** Следующая дата повтора от текущего срока [base]; неизвестное правило — без сдвига (как раньше). */
    fun nextRepeatDate(base: LocalDate, rule: String): LocalDate = when {
        rule == "daily" -> base.plusDays(1)
        rule == "weekly" -> base.plusWeeks(1)
        rule == "monthly" -> base.plusMonths(1)
        rule.startsWith("every:") -> {
            val (n, unit) = parseEvery(rule)
            when (unit) {
                "w" -> base.plusWeeks(n.toLong())
                "m" -> base.plusMonths(n.toLong())
                else -> base.plusDays(n.toLong())
            }
        }
        rule.startsWith("days:") -> {
            val days = parseDays(rule)
            if (days.isEmpty()) base.plusDays(1)
            else generateSequence(base.plusDays(1)) { it.plusDays(1) }.first { it.dayOfWeek.value in days }
        }
        else -> base
    }

    /** Эпоха цикла подзадачи на дату: день / понедельник недели / месяц / номер периода / последний день days: ≤ даты. */
    fun cycleKeyFor(rule: String, today: LocalDate): String = when {
        rule == "daily" -> Dates.toIso(today)
        rule == "weekly" -> Dates.toIso(today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)))
        rule == "monthly" -> "%04d-%02d".format(today.year, today.monthValue)
        rule.startsWith("every:") -> {
            val (n, unit) = parseEvery(rule)
            when (unit) {
                "w" -> (today.toEpochDay() / (7L * n)).toString()
                "m" -> ((today.year * 12L + today.monthValue - 1) / n).toString()
                else -> (today.toEpochDay() / n).toString()
            }
        }
        rule.startsWith("days:") -> {
            val days = parseDays(rule)
            if (days.isEmpty()) Dates.toIso(today)
            else Dates.toIso(generateSequence(today) { it.minusDays(1) }.first { it.dayOfWeek.value in days })
        }
        else -> Dates.toIso(today)
    }

    /**
     * Ленивый сброс циклических подзадач: эпоха цикла сменилась → done=false, кто/когда очищаются,
     * ключ обновляется. Родительская задача ([Task.done]) не участвует — циклы живут сами.
     */
    fun resetCycles(subtasks: List<Subtask>, today: LocalDate): List<Subtask> {
        if (subtasks.none { it.hasCycle }) return subtasks
        var changed = false
        val out = subtasks.map { st ->
            if (!st.hasCycle) return@map st
            val key = cycleKeyFor(st.repeatRule, today)
            if (st.cycleKey == key) st
            else {
                changed = true
                st.copy(done = false, cycleKey = key, doneByUid = "", doneAt = null)
            }
        }
        return if (changed) out else subtasks
    }

    /** Человеческая подпись правила для чипов/карточек: «ежедневно», «каждые 7 дн.», «пн, ср». */
    fun label(rule: String): String = when {
        rule == "daily" -> "ежедневно"
        rule == "weekly" -> "еженедельно"
        rule == "monthly" -> "ежемесячно"
        rule.startsWith("every:") -> {
            val (n, unit) = parseEvery(rule)
            when {
                unit == "d" && n == 1 -> "каждый день"
                unit == "d" -> "каждые $n дн."
                unit == "w" && n == 1 -> "каждую неделю"
                unit == "w" -> "каждые $n нед."
                unit == "m" && n == 1 -> "каждый месяц"
                else -> "каждые $n мес."
            }
        }
        rule.startsWith("days:") -> parseDays(rule).sorted().joinToString(", ") { WD[it] }
        else -> ""
    }
}

data class Task(
    @DocumentId val id: String = "",
    val title: String = "",
    val notes: String = "",
    /** uid исполнителя; пустая строка — «вместе». */
    val assigneeUid: String = "",
    /** Срок: полночь дня в локальной зоне (epoch millis). null — без срока. */
    val dueDate: Long? = null,
    /** Время в пределах дня «HH:mm» (необязательно). */
    val dueTime: String = "",
    /** Период повтора: none / daily / weekly / monthly. */
    val repeatRule: String = "none",
    /** «Чья очередь»: при закрытии следующая копия достаётся другому партнёру. */
    val rotate: Boolean = false,
    /** 0 — нет, 1 — низкий, 2 — средний, 3 — высокий. */
    val priority: Int = 0,
    val tags: List<String> = emptyList(),
    val subtasks: List<Subtask> = emptyList(),
    val done: Boolean = false,
    val doneByUid: String = "",
    val doneAt: Long? = null,
    /** «Подпихнуть»: когда и кто напомнил исполнителю. */
    val nudgedAt: Long? = null,
    val nudgedByUid: String = "",
    /** Запланированное событие в системном календаре: id события и чей это календарь (события локальны для телефона). */
    val calendarEventId: Long? = null,
    val calendarOwnerUid: String = "",
    val createdByUid: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    @get:Exclude
    val isRepeating: Boolean get() = repeatRule != "none" && repeatRule.isNotBlank()

    @get:Exclude
    val allSubtasksDone: Boolean get() = subtasks.isNotEmpty() && subtasks.all { it.done }

    @get:Exclude
    val subtasksDone: Int get() = subtasks.count { it.done }
}

/** `taskTemplates/{templateId}` — заготовка задачи: всё, кроме срока и исполнителя (их выбирают при применении). */
data class TaskTemplate(
    @DocumentId val id: String = "",
    val title: String = "",
    val notes: String = "",
    /** Исполнитель по умолчанию: uid, "" — вместе, null — спрашивать при применении. */
    val defaultAssigneeUid: String? = null,
    val repeatRule: String = "none",
    val rotate: Boolean = false,
    val priority: Int = 0,
    val tags: List<String> = emptyList(),
    val subtasks: List<Subtask> = emptyList(),
    val createdByUid: String = "",
    val createdAt: Long = 0L,
    val useCount: Int = 0,
) {
    /** Новая задача из шаблона; срок и исполнитель — на усмотрение вызывающего. */
    fun toTask(assigneeUid: String, dueDate: Long?, createdByUid: String): Task = Task(
        title = title,
        notes = notes,
        assigneeUid = assigneeUid,
        dueDate = dueDate,
        repeatRule = repeatRule,
        rotate = rotate,
        priority = priority,
        tags = tags,
        subtasks = subtasks.map { it.copy(done = false) },
        createdByUid = createdByUid,
    )

    companion object {
        fun from(task: Task, byUid: String): TaskTemplate = TaskTemplate(
            title = task.title,
            notes = task.notes,
            defaultAssigneeUid = task.assigneeUid.takeIf { it.isNotBlank() },
            repeatRule = task.repeatRule,
            rotate = task.rotate,
            priority = task.priority,
            tags = task.tags,
            subtasks = task.subtasks.map { it.copy(done = false) },
            createdByUid = byUid,
            createdAt = Dates.now(),
        )
    }
}

/** Базовые теги задач — чтобы не выдумывать с нуля. Свои теги добавляются поверх. */
object TaskTags {
    val BASE: List<String> = listOf(
        // дом
        "дом", "уборка", "стирка", "глажка", "посуда", "мусор", "ремонт", "порядок", "окна", "балкон",
        // быт и покупки
        "покупки", "продукты", "аптека", "хозтовары", "заказ", "доставка", "возврат",
        // еда
        "готовка", "ужин", "заготовки",
        // питомцы и растения
        "кот", "собака", "питомцы", "цветы",
        // платежи и документы
        "оплата", "жкх", "кредит", "документы", "налоги", "страховка",
        // здоровье и забота
        "здоровье", "врач", "спорт", "аптечка",
        // авто и техника
        "авто", "техника", "телефон", "подписки",
        // семья и праздники
        "семья", "родители", "подарок", "праздник", "гости", "годовщина",
        // планы
        "поездка", "отпуск", "дача", "сад",
        // работа и прочее
        "работа", "учёба", "важно", "срочно", "идея", "когда-нибудь",
    )
}

/**
 * `pokes/{pokeId}` — «тык»: короткое сообщение-уведомление партнёру, чтобы привлечь внимание.
 * [kind] выбирает канал уведомления (на Nothing Phone к каждому каналу привязывается свой Glyph-паттерн):
 * attention — обычный тык, love — нежности, urgent — срочно.
 */
data class Poke(
    @DocumentId val id: String = "",
    val fromUid: String = "",
    val toUid: String = "",
    val emoji: String = "👋",
    val text: String = "",
    val kind: String = "attention",
    val createdAt: Long = 0L,
)

data class PokePreset(val emoji: String, val text: String, val kind: String)

/** Готовые «тыки» — жизненные ситуации; своё сообщение тоже можно написать. */
object PokePresets {
    const val ATTENTION = "attention"
    const val LOVE = "love"
    const val URGENT = "urgent"

    val attention = listOf(
        PokePreset("📱", "Возьми телефон", ATTENTION),
        PokePreset("💬", "Глянь сообщения", ATTENTION),
        PokePreset("📞", "Позвони, когда сможешь", ATTENTION),
        PokePreset("🧭", "Ты где?", ATTENTION),
        PokePreset("🍽️", "Иди кушать", ATTENTION),
        PokePreset("☕", "Сделаешь чай?", ATTENTION),
        PokePreset("🚗", "Выходи, я у подъезда", ATTENTION),
        PokePreset("🥖", "Купи хлеб по пути", ATTENTION),
        PokePreset("⏰", "Не забудь, мы договаривались", ATTENTION),
        PokePreset("🛒", "Загляни в список покупок", ATTENTION),
    )
    val love = listOf(
        PokePreset("💛", "Скучаю", LOVE),
        PokePreset("🤗", "Обними меня", LOVE),
        PokePreset("😘", "Люблю тебя", LOVE),
        PokePreset("☀️", "Доброе утро", LOVE),
        PokePreset("🌙", "Спокойной ночи", LOVE),
        PokePreset("🏠", "Жду тебя дома", LOVE),
        PokePreset("🫶", "Думаю о тебе", LOVE),
    )
    val urgent = listOf(
        PokePreset("🚨", "Срочно позвони!", URGENT),
        PokePreset("🆘", "Нужна помощь, ответь", URGENT),
        PokePreset("🔥", "Что-то случилось, перезвони", URGENT),
    )
    val all: List<PokePreset> get() = attention + love + urgent
}

/** `shoppingItems/{itemId}` */
data class ShoppingItem(
    @DocumentId val id: String = "",
    val name: String = "",
    val quantity: Double = 1.0,
    val unit: String = "шт",
    /** Отдел магазина: овощи, молочка, мясо, бакалея, бытовая химия… */
    val category: String = "",
    val checked: Boolean = false,
    val checkedByUid: String = "",
    val checkedAt: Long? = null,
    val addedByUid: String = "",
    val addedFromRecipeId: String = "",
    val createdAt: Long = 0L,
    val note: String = "",
    /** Ф11 (23.12): срок в днях от покупки (голос/каталог ставят defaultExpiryDays отдела); null — без срока. */
    val expiryDays: Int? = null,
) {
    @get:Exclude
    val quantityLabel: String get() = formatQuantity(quantity, unit)
}

/** «2 кг», «1 шт», «0,5 л». */
fun formatQuantity(quantity: Double, unit: String): String {
    val rounded = Math.round(quantity * 100) / 100.0
    val q = if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toString().replace('.', ',').trimEnd('0').trimEnd(',')
    return if (unit.isBlank()) q else "$q $unit"
}

/** `purchaseHistory/{itemId}` — для автоподсказок. */
data class PurchaseHistoryItem(
    @DocumentId val id: String = "",
    val name: String = "",
    val category: String = "",
    val lastBoughtAt: Long = 0L,
    val buyCount: Int = 0,
)

/**
 * Запасы дома: три одинаковых по структуре коллекции — `pantry` (Продукты), `household` (Бытовая химия и расходники),
 * `medicine` (Аптечка). Купленное из «Закупок» раскладывается по ним автоматически по отделу товара.
 */
enum class StockKind(val id: String, val title: String, val emoji: String, val collection: String) {
    FOOD("food", "Продукты", "🍎", "pantry"),
    CHEMISTRY("household", "Быт", "🧴", "household"),
    MEDICINE("meds", "Аптечка", "💊", "medicine");

    companion object {
        fun of(id: String?): StockKind = entries.firstOrNull { it.id == id } ?: FOOD
    }
}

/**
 * Ф3: отдел запасов как настраиваемая сущность (план одобрен владельцем 25.12.2026).
 * [id] стабилен и не меняется при переименовании; отдел по-прежнему = коллекция Firestore:
 * у встроенных — историческая ([StockKind.collection]), у своих — `stock_<id>`.
 */
data class StockDepartment(
    val id: String = "",
    val title: String = "",
    val emoji: String = "",
    val collection: String = "",
) {
    /** Встроенный ли это отдел (коллекция никогда не переименовывается). */
    val builtinKind: StockKind? get() = StockKind.entries.firstOrNull { it.id == id && it.collection == collection }
}

/** Ф3: правка встроенного отдела в настройках семьи (пустое поле — оставить встроенное значение). */
data class StockDepartmentOverride(val title: String = "", val emoji: String = "")

/** Ф3: свой отдел запасов в настройках семьи (коллекция вычисляется из [id]). */
data class CustomStockDepartment(val id: String = "", val title: String = "", val emoji: String = "📦")

/** `kitchenSettings/main` — отделы запасов семьи (Ф3). */
data class KitchenSettings(
    /** Правки встроенных отделов: id отдела → новое имя/эмодзи (пусто — не правили). */
    val builtinOverrides: Map<String, StockDepartmentOverride> = emptyMap(),
    /** Свои отделы (свои коллекции `stock_<id>`), порядок — после встроенных. */
    val customDepartments: List<CustomStockDepartment> = emptyList(),
    val updatedAt: Long = 0L,
)

/** Ф3: сборка эффективного списка отделов из встроенных и настроек семьи. */
object StockDepartments {
    val BUILTINS: List<StockDepartment> = StockKind.entries.map { StockDepartment(it.id, it.title, it.emoji, it.collection) }

    fun collectionForCustom(id: String): String = "stock_$id"

    /** Эффективный список: встроенные (с правками имени/эмодзи) + свои, в заданном порядке. */
    fun effective(settings: KitchenSettings): List<StockDepartment> {
        val builtins = BUILTINS.map { b ->
            val o = settings.builtinOverrides[b.id]
            b.copy(
                title = o?.title?.takeIf { it.isNotBlank() } ?: b.title,
                emoji = o?.emoji?.takeIf { it.isNotBlank() } ?: b.emoji,
            )
        }
        val customs = settings.customDepartments
            .filter { it.id.isNotBlank() && it.title.isNotBlank() }
            .map { StockDepartment(it.id, it.title, it.emoji.ifBlank { "📦" }, collectionForCustom(it.id)) }
        return builtins + customs
    }

    /** Отдел по стабильному id из эффективного списка; null — такого отдела нет. */
    fun byId(id: String, settings: KitchenSettings): StockDepartment? =
        effective(settings).firstOrNull { it.id == id }

    /** Эффективный отдел встроенного вида (для маршрутизации из Закупок). */
    fun forKind(kind: StockKind, settings: KitchenSettings): StockDepartment =
        effective(settings).firstOrNull { it.id == kind.id } ?: BUILTINS.first { it.id == kind.id }
}

/** `pantry|household|medicine/{itemId}` — позиция запасов (продукты, химия, лекарства). */
data class PantryItem(
    @DocumentId val id: String = "",
    val name: String = "",
    /** Срок годности: локальная полночь дня (epoch millis); null — без срока. */
    val expiresAt: Long? = null,
    val quantity: Double = 1.0,
    val unit: String = "шт",
    val category: String = "",
    val note: String = "",
    /** Для аптечки: от чего («от головы», «при простуде»). */
    val purpose: String = "",
    val addedByUid: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    @get:Exclude
    val expiresOn: java.time.LocalDate? get() = expiresAt?.let { Dates.epochMillisToLocalDate(it) }
}

/** Ингредиент рецепта. `qty = 0` — «по вкусу»/без количества. */
data class Ingredient(
    val name: String = "",
    val qty: Double = 0.0,
    val unit: String = "",
    /** Необязательный: «по вкусу», «мелко нарезать». */
    val note: String = "",
) {
    @get:Exclude
    val label: String get() = buildString {
        append(name)
        if (qty > 0) append(" — ").append(formatQuantity(qty, unit)) else if (unit.isNotBlank()) append(" — ").append(unit)
        if (note.isNotBlank()) append(" (").append(note).append(")")
    }
}

/** `recipes/{recipeId}` */
data class Recipe(
    @DocumentId val id: String = "",
    val title: String = "",
    val description: String = "",
    val photoBase64Webp: String = "",
    /** Ссылка на картинку из импорта (если фото не сохранено локально). */
    val photoUrl: String = "",
    val ingredients: List<Ingredient> = emptyList(),
    val steps: List<String> = emptyList(),
    val sourceUrl: String = "",
    val portions: Int = 2,
    /** Общее время, минут (0 — не указано). */
    val totalMinutes: Int = 0,
    val tags: List<String> = emptyList(),
    val favorite: Boolean = false,
    val createdByUid: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val timesCooked: Int = 0,
    val lastCookedAt: Long? = null,
) {
    @get:Exclude
    val emoji: String get() = RecipeTags.emojiFor(tags, title)
}

/** Тип приёма пищи для плана меню. */
enum class MealType(val id: String, val title: String, val emoji: String) {
    BREAKFAST("breakfast", "Завтрак", "🍳"),
    LUNCH("lunch", "Обед", "🍲"),
    DINNER("dinner", "Ужин", "🍝");

    companion object {
        fun of(id: String): MealType = entries.firstOrNull { it.id == id } ?: DINNER
    }
}

/** `menuPlan/{dateId}` — dateId в формате yyyy-MM-dd_mealType. */
data class MenuPlanEntry(
    @DocumentId val id: String = "",
    val date: String = "",
    val recipeId: String = "",
    /** breakfast / lunch / dinner */
    val mealType: String = "dinner",
    /** Свободный текст без рецепта: «Заказать суши», «У мамы». */
    val title: String = "",
    val note: String = "",
    /** Сколько порций готовим (0 — как в рецепте). Автоменю ставит с запасом на несколько дней. */
    val portions: Int = 0,
    /** Если блюдо готовили заранее (на 2–3 дня) — дата, когда готовили; покупки для таких ячеек не считаем. */
    val leftoverOf: String = "",
    val setByUid: String = "",
    val updatedAt: Long = 0L,
) {
    @get:Exclude
    val isLeftover: Boolean get() = leftoverOf.isNotBlank() && leftoverOf != date

    companion object {
        fun idFor(dateIso: String, meal: MealType): String = "${dateIso}_${meal.id}"
    }
}

/** `expenses/{expenseId}` — общий расход пары (или перевод «рассчитаться»). */
data class Expense(
    @DocumentId val id: String = "",
    val title: String = "",
    /** Легаси-сумма в рублях (Double): читается только из старых документов; новые записи дублируют сюда amountKopecks ради отката на старую версию. */
    val amount: Double = 0.0,
    /** Сумма в копейках (пакет «Деньги в копейках»): null — старый документ, берём [amount]. */
    val amountKopecks: Long? = null,
    val paidByUid: String = "",
    /** Историческое поле (деление трат убрано в 0.6.2 — в паре никто никому не должен). Не используется. */
    val splitRatio: Double = 0.5,
    val category: String = "",
    /** Ф2: подкатегория внутри [category] (имя); пустая — у категории нет подкатегорий или трата старая. */
    val subcategory: String = "",
    /** Момент траты, epoch millis. */
    val date: Long = 0L,
    /** Сырая строка QR-кода чека ФНС: t=...&s=...&fn=...&i=...&fp=...&n=1 */
    val receiptFnQrRaw: String = "",
    val note: String = "",
    /** expense — трата; settle — устаревший тип «перевод» (0.6.0–0.6.1), в списках скрывается. */
    val kind: String = KIND_EXPENSE,
    /** Если создан из регулярного платежа — его id и период yyyy-MM. */
    val recurringId: String = "",
    val period: String = "",
    val createdByUid: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    @get:Exclude
    val isSettle: Boolean get() = kind == KIND_SETTLE
    /** Сумма в копейках: приоритет новому полю, fallback — легаси-рубли. */
    @get:Exclude
    val amountK: Long get() = amountKopecks ?: app.duo.home.core.util.Money.rublesToKopecks(amount)

    @get:Exclude
    val emoji: String get() = if (isSettle) "🤝" else ExpenseCategories.emojiFor(category)

    companion object {
        const val KIND_EXPENSE = "expense"
        const val KIND_SETTLE = "settle"
    }
}

/** `recurringPayments/{paymentId}` — ЖКХ, интернет, аренда, подписки. */
data class RecurringPayment(
    @DocumentId val id: String = "",
    val title: String = "",
    /** Ожидаемая сумма (0 — каждый раз разная, вводим при оплате). Легаси в рублях — см. Expense.amountKopecks. */
    val amount: Double = 0.0,
    /** Сумма в копейках; null — старый документ. */
    val amountKopecks: Long? = null,
    val dayOfMonth: Int = 1,
    val category: String = "ЖКХ",
    val active: Boolean = true,
    /** Историческое поле (деление убрано в 0.6.2). Не используется. */
    val splitRatio: Double = 0.5,
    /** Последний оплаченный период yyyy-MM. */
    val lastPaidPeriod: String = "",
    val lastPaidAt: Long = 0L,
    /** Кто оплатил последний период. */
    val lastPaidByUid: String = "",
    val note: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    /** Ожидаемая сумма в копейках: приоритет новому полю, fallback — легаси-рубли. */
    @get:Exclude
    val amountK: Long get() = amountKopecks ?: app.duo.home.core.util.Money.rublesToKopecks(amount)
}

/** `meterReadings/{readingId}` — показание счётчика. */
data class MeterReading(
    @DocumentId val id: String = "",
    /** [MeterType.id]: cold / hot / electric / electric_night / gas / heat */
    val type: String = "",
    val value: Double = 0.0,
    /** День передачи показаний, epoch millis. */
    val date: Long = 0L,
    val enteredByUid: String = "",
    val createdAt: Long = 0L,
)

/** `financeSettings/main` — тарифы и настройки финансов семьи. */
data class FinanceSettings(
    /** Тариф за единицу по типу счётчика (₽ за м³ / кВт·ч). Легаси — см. tariffsKopecks. */
    val tariffs: Map<String, Double> = emptyMap(),
    /** Тарифы в копейках за единицу (пакет «Деньги в копейках»). */
    val tariffsKopecks: Map<String, Long> = emptyMap(),
    /** Какие счётчики есть в квартире (id типов). Пусто — холодная, горячая, электро. */
    val meters: List<String> = emptyList(),
    /** Месячный бюджет на общие траты (0 — не задан). Легаси в рублях — см. monthlyBudgetKopecks. */
    val monthlyBudget: Double = 0.0,
    /** Бюджет в копейках; null — старый документ. */
    val monthlyBudgetKopecks: Long? = null,
    /** Пользовательские категории трат семьи (добавляются в редакторе траты). */
    val customCategories: List<ExpenseCategories.CustomCategory> = emptyList(),
    /** У4 (фидбек 24.12): убранные из списка встроенные категории (имена); история трат сохраняется. */
    val hiddenCategories: List<String> = emptyList(),
    /** У4: правки эмодзи встроенных категорий: имя встроенной → эмодзи (название встроенной не меняется). */
    val builtinEmoji: Map<String, String> = emptyMap(),
    /**
     * Лимиты по категориям (PR-6): имя категории → сумма в месяц (0/нет ключа — лимита нет).
     * Показываются в статистике месяца вместе с темпом.
     */
    val categoryLimits: Map<String, Double> = emptyMap(),
    /** Лимиты категорий в копейках. */
    val categoryLimitsKopecks: Map<String, Long> = emptyMap(),
    // ---- Ф2 «Подкатегории финансовых категорий» ----
    /** Свои подкатегории семьи: имя родителя → имена подкатегорий (для встроенных и своих родителей). */
    val customSubcategories: Map<String, List<String>> = emptyMap(),
    /** Скрытые встроенные подкатегории: имя родителя → исходные имена встроенных. */
    val hiddenSubcategories: Map<String, List<String>> = emptyMap(),
    /** Переименованные встроенные подкатегории: родитель → (исходное имя → новое имя). */
    val renamedSubcategories: Map<String, Map<String, String>> = emptyMap(),
    /** Лимиты подкатегорий (Ф2): ключ «Родитель/Подкатегория» → сумма в месяц (0/нет ключа — лимита нет). */
    val subcategoryLimits: Map<String, Double> = emptyMap(),
    /** Лимиты подкатегорий в копейках. */
    val subcategoryLimitsKopecks: Map<String, Long> = emptyMap(),
    /** Закреплённые быстрые траты (PR-6): тап = запись траты. */
    val pinned: List<PinnedExpense> = emptyList(),
    val updatedAt: Long = 0L,
) {
    /** Бюджет в копейках: приоритет новому полю, fallback — легаси-рубли. */
    @get:Exclude
    val monthlyBudgetK: Long get() = monthlyBudgetKopecks ?: app.duo.home.core.util.Money.rublesToKopecks(monthlyBudget)

    /** Тариф в копейках за единицу по типу счётчика или null, если не задан ни в новом, ни в легаси поле. */
    fun tariffKopecks(typeId: String): Long? =
        tariffsKopecks[typeId] ?: tariffs[typeId]?.let { app.duo.home.core.util.Money.rublesToKopecks(it) }

    /** Лимит категории в копейках или null (нет лимита). */
    fun categoryLimitKopecks(category: String): Long? =
        categoryLimitsKopecks[category] ?: categoryLimits[category]?.let { app.duo.home.core.util.Money.rublesToKopecks(it) }

    /** Лимит подкатегории («Родитель/Подкатегория») в копейках или null. */
    fun subcategoryLimitKopecks(key: String): Long? =
        subcategoryLimitsKopecks[key] ?: subcategoryLimits[key]?.let { app.duo.home.core.util.Money.rublesToKopecks(it) }
}

/** `promocodes/{promoHashId}` — id = sha1(shop + code) для дедупликации между телефонами. */
data class Promocode(
    @DocumentId val id: String = "",
    val shop: String = "",
    val code: String = "",
    val discount: String = "",
    val expiresAt: Long? = null,
    val used: Boolean = false,
    val sourcePackage: String = "",
    val createdAt: Long = 0L,
) {
    companion object {
        /** Детерминированный id: один и тот же код с двух телефонов не задвоится. */
        fun hashId(shop: String, code: String): String {
            val raw = (shop.trim().lowercase() + "|" + code.trim().uppercase()).toByteArray()
            val digest = java.security.MessageDigest.getInstance("SHA-1").digest(raw)
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}

/** `parcels/{parcelId}` */
data class Parcel(
    @DocumentId val id: String = "",
    val shop: String = "",
    val qrImageBase64Webp: String = "",
    val barcodeValue: String = "",
    val pickupCodeDigits: String = "",
    val pickupAddress: String = "",
    val comment: String = "",
    val storageDeadline: Long? = null,
    /** ожидается / забрано / получено (Ф11: «получено» = дошло домой; старые документы без поля — ок). */
    val status: String = "ожидается",
    /** Ф11 (23.12): свои скриншоты посылки, WebP ≤1024, максимум 3, без шифрования. */
    val screenshotsBase64Webp: List<String> = emptyList(),
    val createdAt: Long = 0L,
)

/** `wiki/{articleId}` */
data class WikiArticle(
    @DocumentId val id: String = "",
    val title: String = "",
    /** Раздел вики: «О нас», «Размеры», «Документы», «Здоровье», «Разное» («Дом»/«Питомцы»
     *  убраны из вики по замечанию 23.12 — живут в своих экранах). */
    val category: String = "",
    val content: String = "",
    /** Кому относится: "" — общая, иначе uid владельца (замечание 23.12). */
    val ownerUid: String = "",
    /** 🔒 Секретная статья: текст хранится в Firestore зашифрованным (FamilyCrypto, AES-256-GCM). */
    val secret: Boolean = false,
    val updatedAt: Long = 0L,
    val updatedByUid: String = "",
    val createdAt: Long = 0L,
)

/** `medicine/{itemId}` */
data class MedicineItem(
    @DocumentId val id: String = "",
    val name: String = "",
    val expiresAt: Long? = null,
    val quantity: String = "",
    val purpose: String = "",
)

/** `maintenance/{itemId}` — расходники и ТО дома. */
data class MaintenanceItem(
    @DocumentId val id: String = "",
    val title: String = "",
    val intervalDays: Int = 30,
    val lastDoneAt: Long = 0L,
    val nextDueAt: Long = 0L,
    val note: String = "",
    val createdByUid: String = "",
) {
    @get:Exclude
    val nextDueOn: java.time.LocalDate? get() = nextDueAt.takeIf { it > 0 }?.let { Dates.epochMillisToLocalDate(it) }
}

/** `importantDates/{dateId}` */
data class ImportantDate(
    @DocumentId val id: String = "",
    val title: String = "",
    /** ISO-дата yyyy-MM-dd. */
    val date: String = "",
    val remindDaysBefore: Int = 7,
    val repeatYearly: Boolean = true,
    /** birthday / anniversary / countdown / other — для иконки в «Радаре дат». */
    val kind: String = "other",
    val note: String = "",
    val createdByUid: String = "",
)

/** `documents/{docId}` — семейный архив: сканы и номера документов. */
data class FamilyDocument(
    @DocumentId val id: String = "",
    val title: String = "",
    /** Личные / Квартира / Авто / Медицина / Гарантии и чеки. */
    val category: String = "",
    /** Чей документ: uid владельца или пусто — общий. */
    val ownerUid: String = "",
    /** Серия/номер — копируется в один тап. */
    val documentNumber: String = "",
    /** ISO yyyy-MM-dd или пусто. */
    val issueDate: String = "",
    val expiryDate: String = "",
    val notes: String = "",
    /** Страницы: WebP ≤ 1024 px по длинной стороне, base64. */
    val pagesBase64Webp: List<String> = emptyList(),
    val createdByUid: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    @get:Exclude
    val expiresOn: java.time.LocalDate? get() = expiryDate.takeIf { it.isNotBlank() }?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
}

/** Категории документов (в порядке показа). */
object DocumentCategories {
    const val PERSONAL = "Личные"
    const val FLAT = "Квартира"
    const val CAR = "Авто"
    const val MEDICAL = "Медицина"
    const val WARRANTY = "Гарантии и чеки"
    val all: List<String> = listOf(PERSONAL, FLAT, CAR, MEDICAL, WARRANTY)
    fun emoji(category: String): String = when (category) {
        PERSONAL -> "🪪"; FLAT -> "🏢"; CAR -> "🚗"; MEDICAL -> "🩺"; WARRANTY -> "🧾"; else -> "📄"
    }
}

/** `links/{linkId}` */
data class SavedLink(
    @DocumentId val id: String = "",
    val url: String = "",
    /** рецепт / свидание / покупка / мем */
    val category: String = "",
    val title: String = "",
    val previewImageUrl: String = "",
    val createdAt: Long = 0L,
)
