package app.duo.home.data.repository

import app.duo.home.core.util.Dates
import app.duo.home.core.util.InviteCodes
import app.duo.home.data.firestore.FirestorePaths
import app.duo.home.data.firestore.toMemberOrNull
import app.duo.home.data.firestore.toObjectOrNull
import app.duo.home.data.model.Family
import app.duo.home.data.model.Member
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.OpenFamily
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FamilyRepositoryImpl @Inject constructor(
    private val db: FirebaseFirestore,
) : FamilyRepository {

    private fun familyDoc(id: String): DocumentReference = db.collection(FirestorePaths.FAMILIES).document(id)
    private fun memberDoc(familyId: String, uid: String): DocumentReference =
        familyDoc(familyId).collection(FirestorePaths.MEMBERS).document(uid)
    private fun userDoc(uid: String): DocumentReference = db.collection(FirestorePaths.USERS).document(uid)

    override fun observeFamily(familyId: String): Flow<Family?> = callbackFlow {
        val reg = familyDoc(familyId).addSnapshotListener { snapshot, error ->
            if (error != null) {
                trySend(null)
                return@addSnapshotListener
            }
            trySend(snapshot?.takeIf { it.exists() }?.toObjectOrNull<Family>())
        }
        awaitClose { reg.remove() }
    }

    override fun observeMembers(familyId: String): Flow<List<Member>> = callbackFlow {
        val reg = familyDoc(familyId).collection(FirestorePaths.MEMBERS).addSnapshotListener { snapshot, error ->
            if (error != null) {
                trySend(emptyList())
                return@addSnapshotListener
            }
            trySend(snapshot?.documents?.mapNotNull { it.toMemberOrNull() }.orEmpty())
        }
        awaitClose { reg.remove() }
    }

    override suspend fun createFamily(me: Member, familyName: String): Result<Family> = runCatching {
        val ref = db.collection(FirestorePaths.FAMILIES).document()
        val family = Family(
            id = ref.id,
            familyName = familyName.ifBlank { "Наш дом" },
            inviteCode = InviteCodes.generate(),
            createdAt = Dates.now(),
            createdByUid = me.uid,
            memberUids = listOf(me.uid),
            memberCount = 1,
        )
        val batch = db.batch()
        batch.set(ref, family)
        batch.set(memberDoc(ref.id, me.uid), me.copy(familyId = ref.id, updatedAt = Dates.now()))
        batch.set(userDoc(me.uid), mapOf(FirestorePaths.FIELD_FAMILY_ID to ref.id, "updatedAt" to Dates.now()), SetOptions.merge())
        batch.commit().await()
        family
    }

    override suspend fun discoverOpenFamilies(excludeUid: String): Result<List<OpenFamily>> = runCatching {
        val snapshot = db.collection(FirestorePaths.FAMILIES)
            .whereEqualTo(FirestorePaths.FIELD_MEMBER_COUNT, 1)
            .limit(5)
            .get()
            .await()
        snapshot.documents
            .mapNotNull { it.toObjectOrNull<Family>() }
            .filter { excludeUid !in it.memberUids }
            .map { family ->
                val founderUid = family.memberUids.firstOrNull() ?: family.createdByUid
                val founder = runCatching { memberDoc(family.id, founderUid).get().await().toMemberOrNull() }.getOrNull()
                OpenFamily(family, founder)
            }
    }

    override suspend fun findByInviteCode(code: String): Result<Family?> = runCatching {
        if (!InviteCodes.isValidCode(code)) return@runCatching null
        // Правила Firestore отдают посторонним только открытые дома (memberCount == 1) — фильтр обязателен.
        db.collection(FirestorePaths.FAMILIES)
            .whereEqualTo(FirestorePaths.FIELD_INVITE_CODE, code)
            .whereEqualTo(FirestorePaths.FIELD_MEMBER_COUNT, 1)
            .limit(1)
            .get()
            .await()
            .documents
            .firstOrNull()
            ?.toObjectOrNull<Family>()
    }

    override suspend fun getFamily(familyId: String): Result<Family?> = runCatching {
        familyDoc(familyId).get().await().toObjectOrNull<Family>()
    }

    override suspend fun join(familyId: String, inviteCode: String, me: Member): Result<Family> = runCatching {
        val ref = familyDoc(familyId)
        val family = db.runTransaction { tx ->
            val snap = tx.get(ref)
            val current = snap.toObjectOrNull<Family>() ?: throw JoinException("Такого дома уже нет 😔")
            if (me.uid in current.memberUids) return@runTransaction current
            if (current.inviteCode != inviteCode) throw JoinException("Код приглашения не подходит. Проверьте цифры ещё раз.")
            if (current.memberCount >= 2) throw JoinException("В этом доме уже двое — Duo создан для пары ❤️")
            tx.update(
                ref,
                mapOf(
                    FirestorePaths.FIELD_MEMBER_UIDS to FieldValue.arrayUnion(me.uid),
                    FirestorePaths.FIELD_MEMBER_COUNT to FieldValue.increment(1),
                ),
            )
            tx.set(memberDoc(familyId, me.uid), me.copy(familyId = familyId, updatedAt = Dates.now()))
            tx.set(userDoc(me.uid), mapOf(FirestorePaths.FIELD_FAMILY_ID to familyId, "updatedAt" to Dates.now()), SetOptions.merge())
            current.copy(memberUids = current.memberUids + me.uid, memberCount = current.memberCount + 1)
        }.await()
        family
    }.recoverCatching { e ->
        throw (e as? JoinException ?: e.cause as? JoinException ?: e)
    }

    override suspend fun updateFamily(familyId: String, familyName: String, relationshipStartDate: String?): Result<Unit> = runCatching {
        familyDoc(familyId).set(
            mapOf("familyName" to familyName.trim().ifBlank { "Наш дом" }, "relationshipStartDate" to relationshipStartDate),
            SetOptions.merge(),
        ).await()
        Unit
    }
}

class JoinException(message: String) : Exception(message)
