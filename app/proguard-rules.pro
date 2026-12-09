# --- Duo: правила R8 ---

# Модели Firestore (десериализация через рефлексию + конструктор без аргументов)
-keep class app.duo.home.data.model.** { *; }
-keepclassmembers class app.duo.home.data.model.** { <init>(); }
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod

# kotlinx.serialization (type-safe маршруты навигации и JSON-бэкапы)
-keepattributes RuntimeVisibleAnnotations, AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class app.duo.home.**$$serializer { *; }
-keepclassmembers class app.duo.home.** { *** Companion; }
-keepclasseswithmembers class app.duo.home.** { kotlinx.serialization.KSerializer serializer(...); }

# Jsoup
-keep class org.jsoup.** { *; }

# ML Kit
-keep class com.google.mlkit.** { *; }

# Coroutines
-dontwarn kotlinx.coroutines.**
