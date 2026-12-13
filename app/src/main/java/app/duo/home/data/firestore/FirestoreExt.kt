package app.duo.home.data.firestore

import android.util.Log
import app.duo.home.data.model.Member
import com.google.firebase.firestore.DocumentSnapshot

/**
 * Безопасная десериализация: испорченный или несовместимый документ никогда не роняет приложение,
 * а попадает в лог (и в отчёт о сбое, если дело дойдёт до него).
 */
inline fun <reified T : Any> DocumentSnapshot.toObjectOrNull(): T? = try {
    toObject(T::class.java)
} catch (e: Exception) {
    Log.e("DuoFirestore", "Не удалось прочитать документ ${maskPath(reference.path)} как ${T::class.simpleName}", e)
    null
}

/**
 * Путь документа для лога (Q11): длинные сегменты — uid, familyId, id документов —
 * маскируются, структура коллекций остаётся читаемой для отладки.
 */
private fun maskPath(path: String): String =
    path.split('/').joinToString("/") { seg -> if (seg.length >= 16) seg.take(4) + "…" else seg }

/** Участник: uid всегда совпадает с id документа, даже если поле в данных отсутствует. */
fun DocumentSnapshot.toMemberOrNull(): Member? = toObjectOrNull<Member>()?.let { m ->
    if (m.uid.isBlank()) m.copy(uid = id) else m
}
