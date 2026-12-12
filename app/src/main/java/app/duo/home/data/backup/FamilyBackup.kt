package app.duo.home.data.backup

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull

/**
 * Полный JSON-бэкап семьи: кодирование/разбор без зависимостей от Android и Firestore —
 * юнит-тесты гоняют round-trip на JVM.
 *
 * Формат:
 * ```json
 * { "duoBackup": 1, "exportedAt": 0, "family": { "familyName": …, "relationshipStartDate": … },
 *   "collections": { "tasks": [ {…} ], … } }
 * ```
 * Документы хранятся со своим `id`; при импорте пишутся в `families/{familyId}/{collection}/{id}`.
 */
object FamilyBackup {

    const val FORMAT_KEY = "duoBackup"
    const val VERSION = 1

    /**
     * Подколлекции семьи, попадающие в бэкап. `members` включён (профили пары),
     * но поля безопасности (`memberUids`, `memberCount`, `inviteCode`) при импорте не перезаписываются —
     * бэкап применяется только к той же семье.
     */
    val COLLECTIONS: List<String> = listOf(
        "members",
        "statuses",
        "tasks",
        "taskTemplates",
        "pokes",
        "shoppingItems",
        "purchaseHistory",
        "pantry",
        "household",
        "recipes",
        "menuPlan",
        "expenses",
        "recurringPayments",
        "meterReadings",
        "financeSettings",
        "promocodes",
        "parcels",
        "wiki",
        "medicine",
        "maintenance",
        "importantDates",
        "links",
        "documents",
    )

    /** Значение Firestore → JsonElement (null, String, числа, булево, списки, карты). */
    fun valueToJson(value: Any?): JsonElement = when (value) {
        null -> JsonNull
        is String -> JsonPrimitive(value)
        is Boolean -> JsonPrimitive(value)
        is Int -> JsonPrimitive(value.toLong())
        is Long -> JsonPrimitive(value)
        is Double -> JsonPrimitive(value)
        is Float -> JsonPrimitive(value.toDouble())
        is List<*> -> buildJsonArray { value.forEach { add(valueToJson(it)) } }
        is Map<*, *> -> buildJsonObject {
            value.forEach { (k, v) -> if (k is String) put(k, valueToJson(v)) }
        }
        // Неизвестный тип (Timestamp, GeoPoint…) — сохраняем как строку, чтобы не терять данные.
        else -> JsonPrimitive(value.toString())
    }

    /** JsonElement → значение для Firestore write. */
    fun jsonToValue(element: JsonElement): Any? = when (element) {
        is JsonNull -> null
        is JsonPrimitive -> when {
            element.isString -> element.content
            // Булево (done/checked/…) — до чисел: «true» не парсится как double.
            element.content == "true" -> true
            element.content == "false" -> false
            element.longOrNull != null && !element.content.contains('.') -> element.longOrNull
            else -> element.content.toDoubleOrNull()
        }
        is JsonArray -> element.map { jsonToValue(it) }
        is JsonObject -> element.mapValues { jsonToValue(it.value) }
    }

    /** Документы одной коллекции: список пар (id, данные). */
    data class CollectionDocs(val docs: List<Pair<String, Map<String, Any?>>>)

    /** Распарсенный бэкап. */
    data class Decoded(
        val familyName: String?,
        val relationshipStartDate: String?,
        val collections: Map<String, CollectionDocs>,
    )

    fun encode(
        familyName: String?,
        relationshipStartDate: String?,
        collections: Map<String, List<Pair<String, Map<String, Any?>>>>,
        exportedAt: Long,
    ): String = buildJsonObject {
        put(FORMAT_KEY, JsonPrimitive(VERSION))
        put("exportedAt", JsonPrimitive(exportedAt))
        put(
            "family",
            buildJsonObject {
                familyName?.let { put("familyName", JsonPrimitive(it)) }
                relationshipStartDate?.let { put("relationshipStartDate", JsonPrimitive(it)) }
            },
        )
        put(
            "collections",
            buildJsonObject {
                collections.forEach { (name, docs) ->
                    put(
                        name,
                        buildJsonArray {
                            docs.forEach { (id, data) ->
                                add(buildJsonObject {
                                    put("id", JsonPrimitive(id))
                                    data.forEach { (k, v) -> put(k, valueToJson(v)) }
                                })
                            }
                        },
                    )
                }
            },
        )
    }.toString()

    /** Разбор бэкапа. Бросает [IllegalArgumentException] для чужих/битых файлов. */
    fun decode(json: String): Decoded {
        val root = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(json) }.getOrNull()
            as? JsonObject ?: throw IllegalArgumentException("Это не файл бэкапа Duo")
        val version = (root[FORMAT_KEY] as? JsonPrimitive)?.longOrNull
            ?: throw IllegalArgumentException("В файле нет отметки бэкапа Duo")
        if (version > VERSION) throw IllegalArgumentException("Бэкап более новой версии Duo ($version) — обновите приложение")
        val family = root["family"] as? JsonObject
        val collectionsRaw = root["collections"] as? JsonObject
            ?: throw IllegalArgumentException("В файле нет данных семьи")
        val collections = collectionsRaw.mapValues { (_, arr) ->
            val list = arr as? JsonArray ?: throw IllegalArgumentException("Неверный формат коллекции")
            CollectionDocs(
                list.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val id = (obj["id"] as? JsonPrimitive)?.content ?: return@mapNotNull null
                    val data = obj.filterKeys { it != "id" }.mapValues { jsonToValue(it.value) }
                    id to data
                },
            )
        }
        return Decoded(
            familyName = (family?.get("familyName") as? JsonPrimitive)?.content,
            relationshipStartDate = (family?.get("relationshipStartDate") as? JsonPrimitive)?.content,
            collections = collections,
        )
    }
}
