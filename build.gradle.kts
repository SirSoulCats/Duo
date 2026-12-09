// Плагины объявляются один раз в Version Catalog и применяются в модуле :app.
// AGP 9.x содержит встроенную поддержку Kotlin, поэтому org.jetbrains.kotlin.android не нужен.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.google.services) apply false
}
