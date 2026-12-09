# ---- Duo ----------------------------------------------------------------
# Firestore (де)сериализуем вручную через Map, рефлексии нет — дополнительных
# правил не требуется. Ниже только то, что нужно для Firebase и Hilt.
-keepattributes Signature
-keepattributes *Annotation*

# Модели данных не должны «схлопываться» при обфускации
-keep class app.duo.home.domain.model.** { *; }

# Firebase Auth/Firestore
-keep class com.google.firebase.** { *; }
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.firebase.**

# Hilt / Dagger
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }

# Kotlin coroutines: служебные классы, которые R8 и так обычно сохраняет
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }
-dontwarn kotlinx.coroutines.**
