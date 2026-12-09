# Duo — правила R8/ProGuard (включены при minify в релизе)
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod

# Firebase / Firestore: модели данных не удаляем
-keep class app.duo.home.domain.model.** { *; }
-keepclassmembers class com.google.firebase.** { *; }

# Hilt
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }

# Kotlin coroutines
-dontwarn kotlinx.coroutines.**
