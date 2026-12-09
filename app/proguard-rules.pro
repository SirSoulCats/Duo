# ============================================================================
# Duo · ProGuard / R8
# ----------------------------------------------------------------------------
# Задача: релизный APK маленький (Glance + Firebase + ML Kit), но ничего не
# ломается. Firebase/ML Kit поставляют собственные consumer-правила, поэтому
# здесь только то, что касается Duo: сериализация, Glance и рефлексия Hilt.
# ============================================================================

# --- Kotlin ---
-keepclassmembers class kotlin.Metadata { public <methods>; }
-dontwarn kotlin.**

# --- kotlinx.serialization (экспорт/импорт бэкапа семьи JSON) ---
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class app.duo.home.** {
    *** Companion;
}
-keepclasseswithmembers class app.duo.home.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class app.duo.home.**$$serializer { *; }

# --- Hilt / Dagger ---
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper { *; }

# --- Glance / AppWidget ---
-keep class androidx.glance.** { *; }
-keep class app.duo.home.widget.** { *; }

# --- Firebase ---
-keep class com.google.firebase.** { *; }
-dontwarn com.google.firebase.**
-keepclassmembers class * {
    @com.google.firebase.firestore.PropertyName <fields>;
}

# --- ML Kit (сканер QR чеков и посылок) ---
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

# --- Activity aliases: R8 не должен выкидывать точки смены иконки ---
-keep class app.duo.home.MainActivity$* { *; }

# --- Отладка: сохраняем имена строк для читаемых стектрейсов в Crashlytics-подобных логах ---
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
