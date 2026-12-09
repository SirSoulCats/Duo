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
    Log.e("DuoFirestore", "Не удалось прочитать документ ${reference.path} как ${T::class.simpleName}", e)
    null
}

/** Участник: uid всегда совпадает с id документа, даже если поле в данных отсутствует. */
fun DocumentSnapshot.toMemberOrNull(): Member? = toObjectOrNull<Member>()?.let { m ->
    if (m.uid.isBlank()) m.copy(uid = id) else m
}
