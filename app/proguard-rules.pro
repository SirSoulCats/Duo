# Duo — правила ProGuard/R8 (minify выключен, правила на будущее)

# Firebase / Firestore модели сериализуются через рефлексию полей документов
-keepclassmembers class app.duo.home.data.model.** { *; }
-keep class app.duo.home.data.model.** { *; }

# Kotlin coroutines
-dontwarn kotlinx.coroutines.**

# Hilt
-keep class dagger.hilt.** { *; }
