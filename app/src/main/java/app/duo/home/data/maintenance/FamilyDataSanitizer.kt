package app.duo.home.data.maintenance

import android.content.Context
import android.util.Log
import app.duo.home.BuildConfig
import app.duo.home.data.firestore.FirestorePaths
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Санитайзер базы семьи (0.8.2.1): вычищает следы тестовой половинки и демо-сидера из прошлых сборок.
 *
 * До 0.8.2.1 в «Разработчику» жила виртуальная партнёрша (`uid = dev-partner`) и кнопка «наполнить дом примерами». Сама она на сервере не создавалась, но её демо-записи (покупки, запасы,
 * вики, ТО, даты, тестовая задача, «подпихивания», тыки) уходили в Firestore с её `uid`. Санитайзер:
 *
 * 1. находит фейковые профили в `members` / `statuses` (uid с маркерами `alice`/`demo`/`fake`/`dev-partner`,
 *    устройство «dev-partner-phone», почта `@duo.local`, либо тестовое имя вне списка `memberUids` семьи) и удаляет их;
 * 2. убирает такие uid из `memberUids`/`memberCount` карточки семьи;
 * 3. проходит по коллекциям семьи и **удаляет** демо-документы (созданы фейковым uid или id с демо-префиксом),
 *    а в настоящих записях **чинит осиротевшие ссылки**: исполнитель задачи → «вместе», «подпихнул» → сброс,
 *    «кто платил» → текущий пользователь (чтобы в «Финансах» не висел фантом, а ротация «чья очередь» не ломалась).
 *
 * Вся логика классификации — чистые функции в companion (покрыты unit-тестами); запись — пакетами по 400 операций.
 * Автозапуск — один раз на семью и версию сборки ([autoRun]); из «Разработчику» можно запустить принудительно.
 */
@Singleton
class FamilyDataSanitizer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
) {
    data class Report(
        val deletedProfiles: Int = 0,
        val deletedDocs: Int = 0,
        val repairedDocs: Int = 0,
        val familyFixed: Boolean = false,
    ) {
        val total: Int get() = deletedProfiles + deletedDocs + repairedDocs + (if (familyFixed) 1 else 0)
        val isEmpty: Boolean get() = total == 0

        /** Текст для тоста/снекбара. */
        fun summary(): String = if (isEmpty) {
            "База чистая: демо-записей и фантомных ссылок не найдено ✨"
        } else {
            buildString {
                append("Убрано: ")
                val parts = mutableListOf<String>()
                if (deletedProfiles > 0) parts += "фейковых профилей $deletedProfiles"
                if (deletedDocs > 0) parts += "демо-записей $deletedDocs"
                if (repairedDocs > 0) parts += "починено ссылок $repairedDocs"
                if (familyFixed) parts += "список участников семьи"
                append(parts.joinToString(", "))
            }
        }
    }

    private val mutex = Mutex()
    private val prefs get() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Автозапуск при старте сессии: один раз для пары (семья, версия сборки). Возвращает отчёт, если прогон был. */
    suspend fun autoRun(familyId: String): Report? {
        val key = "done:$familyId"
        if (prefs.getInt(key, -1) == BuildConfig.VERSION_CODE) return null
        val report = purgeLegacyAliceAndDemoData(familyId).getOrElse { e ->
            Log.w(TAG, "Автоочистка не удалась (повторим в следующий раз)", e)
            return null
        }
        prefs.edit().putInt(key, BuildConfig.VERSION_CODE).apply()
        return report
    }

    /** Полный прогон: фейковые профили + демо-записи + починка ссылок. Безопасно вызывать повторно. */
    suspend fun purgeLegacyAliceAndDemoData(familyId: String): Result<Report> = runCatching {
        mutex.withLock {
            val myUid = auth.currentUser?.uid ?: error("Нет входа в аккаунт")
            val familyRef = db.collection(FirestorePaths.FAMILIES).document(familyId)
            val familySnap = familyRef.get().await()
            val memberUids = (familySnap.get(FirestorePaths.FIELD_MEMBER_UIDS) as? List<*>)?.filterIsInstance<String>().orEmpty()

            // 1. Фейковые uid: из профилей семьи, из списка участников и известные константы старых сборок.
            val membersSnap = familyRef.collection(FirestorePaths.MEMBERS).get().await()
            val fakeUids = LinkedHashSet<String>()
            membersSnap.documents.forEach { d -> if (isFakeMember(d.id, d.data.orEmpty(), myUid, memberUids)) fakeUids += d.id }
            memberUids.filter { isFakeUid(it, myUid) }.forEach { fakeUids += it }
            KNOWN_FAKE_UIDS.filter { it != myUid }.forEach { fakeUids += it }

            val ops = ArrayList<Op>()
            var deletedProfiles = 0
            // Профили и статусы фейков (статус может и не существовать — delete идемпотентен).
            fakeUids.forEach { uid ->
                if (membersSnap.documents.any { it.id == uid }) {
                    ops += Op.Delete(familyRef.collection(FirestorePaths.MEMBERS).document(uid)); deletedProfiles++
                }
                ops += Op.Delete(familyRef.collection(FirestorePaths.STATUSES).document(uid))
            }
            // 2. Карточка семьи.
            val cleanUids = memberUids.filter { it !in fakeUids }
            val familyFixed = cleanUids.size != memberUids.size
            if (familyFixed) {
                ops += Op.Update(familyRef, mapOf(FirestorePaths.FIELD_MEMBER_UIDS to cleanUids, FirestorePaths.FIELD_MEMBER_COUNT to cleanUids.size))
            }
            // 3. Коллекции семьи.
            var deletedDocs = 0
            var repairedDocs = 0
            for (col in SCAN_COLLECTIONS) {
                val snap = runCatching { familyRef.collection(col).get().await() }.getOrNull() ?: continue
                for (d in snap.documents) {
                    val data = d.data ?: continue
                    if (col == FirestorePaths.STATUSES && d.id in fakeUids) continue // уже в списке на удаление
                    when (val v = classify(d.id, data, fakeUids, myUid)) {
                        Verdict.Keep -> Unit
                        Verdict.Delete -> { ops += Op.Delete(d.reference); deletedDocs++ }
                        is Verdict.Repair -> { ops += Op.Update(d.reference, v.patch); repairedDocs++ }
                    }
                }
            }
            // 4. Пакетная запись (лимит Firestore — 500 операций на batch).
            ops.chunked(BATCH_LIMIT).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { op ->
                    when (op) {
                        is Op.Delete -> batch.delete(op.ref)
                        is Op.Update -> batch.update(op.ref, op.patch.mapValues { (_, v) -> v ?: FieldValue.delete() })
                    }
                }
                batch.commit().await()
            }
            Report(deletedProfiles = deletedProfiles, deletedDocs = deletedDocs, repairedDocs = repairedDocs, familyFixed = familyFixed)
                .also { Log.i(TAG, "Санитайзер семьи …${familyId.takeLast(4)}: ${it.summary()} (операций ${ops.size})") }
        }
    }

    private sealed interface Op {
        data class Delete(val ref: DocumentReference) : Op
        data class Update(val ref: DocumentReference, val patch: Map<String, Any?>) : Op
    }

    sealed interface Verdict {
        data object Keep : Verdict
        data object Delete : Verdict
        /** Патч для `update`: `null` в значении = удалить поле. */
        data class Repair(val patch: Map<String, Any?>) : Verdict
    }

    companion object {
        private const val TAG = "FamilyDataSanitizer"
        private const val PREFS = "duo_sanitizer"
        private const val BATCH_LIMIT = 400

        /** uid тестовой половинки и её телефона из сборок 0.3–0.8.2. */
        const val LEGACY_FAKE_UID = "dev-partner"
        const val LEGACY_FAKE_DEVICE_ID = "dev-partner-phone"
        const val LEGACY_FAKE_EMAIL = "test-partner@duo.local"
        val KNOWN_FAKE_UIDS: Set<String> = setOf(LEGACY_FAKE_UID)

        /** Подстроки в uid, однозначно выдающие фейк. */
        val FAKE_UID_MARKERS: List<String> = listOf("alice", "demo", "fake", "dev-partner", "test-partner")

        /** Имена тестовой половинки (сравнение без регистра и лишних пробелов). */
        val FAKE_NAMES: Set<String> = setOf("алиса", "алиса (тест)", "alice", "alice (test)")

        /** Префиксы id демо-документов сидеров. */
        val DEMO_ID_PREFIXES: List<String> = listOf("demo-", "demo_", "alice-", "alice_", "fake-", "fake_", "seed-", "seed_", "dev-partner")

        /** Поля «кто создал/добавил»: фейк в них = демо-документ целиком → удаляем. */
        val OWNER_FIELDS: List<String> = listOf("createdByUid", "addedByUid", "authorUid", "fromUid", "toUid", "uid")

        /** Поля-ссылки, которые чиним на «вместе/никто» (""), если они указывают на фейк. */
        val CLEAR_FIELDS: List<String> = listOf("assigneeUid", "nudgedByUid", "calendarOwnerUid", "defaultAssigneeUid", "ownerUid", "checkedByUid", "doneByUid")

        /** Поля-ссылки, которые перепривязываем на текущего пользователя (деньги и показания должны иметь автора). */
        val REASSIGN_FIELDS: List<String> = listOf("paidByUid", "lastPaidByUid", "enteredByUid", "setByUid", "updatedByUid")

        /** Коллекции, которые сканируем (без `recipes` и `documents`: тяжёлые base64 и сидер их не трогал). */
        val SCAN_COLLECTIONS: List<String> = listOf(
            FirestorePaths.STATUSES, FirestorePaths.TASKS, FirestorePaths.TASK_TEMPLATES, FirestorePaths.POKES,
            FirestorePaths.SHOPPING_ITEMS, FirestorePaths.PURCHASE_HISTORY, FirestorePaths.PANTRY, FirestorePaths.HOUSEHOLD,
            FirestorePaths.MEDICINE, FirestorePaths.EXPENSES, FirestorePaths.RECURRING_PAYMENTS, FirestorePaths.METER_READINGS,
            FirestorePaths.WIKI, FirestorePaths.MAINTENANCE, FirestorePaths.IMPORTANT_DATES, FirestorePaths.PROMOCODES,
            FirestorePaths.PARCELS, FirestorePaths.LINKS, FirestorePaths.MENU_PLAN,
        )

        fun isFakeUid(uid: String, myUid: String): Boolean {
            if (uid.isBlank() || uid == myUid) return false
            val low = uid.lowercase()
            return FAKE_UID_MARKERS.any { low.contains(it) }
        }

        fun isFakeName(name: Any?): Boolean = (name as? String)?.trim()?.lowercase() in FAKE_NAMES

        /**
         * Профиль в `members/{uid}` — фейк, если: uid с маркером; устройство тестового телефона; тестовая почта;
         * либо тестовое имя, но **не** в `memberUids` семьи (настоящего партнёра с таким же именем, который в семье, не трогаем).
         */
        fun isFakeMember(uid: String, data: Map<String, Any?>, myUid: String, memberUids: List<String>): Boolean {
            if (uid == myUid) return false
            if (isFakeUid(uid, myUid)) return true
            if ((data["email"] as? String)?.equals(LEGACY_FAKE_EMAIL, ignoreCase = true) == true) return true
            val devices = (data["devices"] as? List<*>).orEmpty()
            if (devices.any { (it as? Map<*, *>)?.get("deviceId") == LEGACY_FAKE_DEVICE_ID }) return true
            if (isFakeName(data["displayName"]) && uid !in memberUids) return true
            // Любой профиль, которого нет в списке участников, — фантом (настоящие пишутся в memberUids при создании/присоединении).
            return memberUids.isNotEmpty() && uid !in memberUids && memberUids.size >= 2
        }

        fun looksLikeDemoId(id: String): Boolean = DEMO_ID_PREFIXES.any { id.lowercase().startsWith(it) }

        /** Классификация документа коллекции семьи. */
        fun classify(id: String, data: Map<String, Any?>, fakeUids: Set<String>, myUid: String): Verdict {
            if (fakeUids.isEmpty() && !looksLikeDemoId(id)) return Verdict.Keep
            if (looksLikeDemoId(id)) return Verdict.Delete
            if (OWNER_FIELDS.any { (data[it] as? String)?.let { v -> v in fakeUids } == true }) return Verdict.Delete
            val patch = LinkedHashMap<String, Any?>()
            CLEAR_FIELDS.forEach { f -> if ((data[f] as? String)?.let { it in fakeUids } == true) patch[f] = "" }
            REASSIGN_FIELDS.forEach { f -> if ((data[f] as? String)?.let { it in fakeUids } == true) patch[f] = myUid }
            if ("nudgedByUid" in patch) patch["nudgedAt"] = null
            return if (patch.isEmpty()) Verdict.Keep else Verdict.Repair(patch)
        }
    }
}
