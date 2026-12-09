package com.sirsoulcats.duo.domain.model

/** Откуда читать документ семьи. DEFAULT — стандартная логика Firestore (кэш + сервер). */
enum class FamilySource {
    DEFAULT,
    CACHE,
    SERVER,
}
