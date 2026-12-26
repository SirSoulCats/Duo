import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.google.services)
    // Baseline Profile (PR-8): генератор живёт в :benchmark, задача — :app:generateBaselineProfile
    alias(libs.plugins.androidx.baselineprofile)
    alias(libs.plugins.detekt)
}

// ---------------------------------------------------------------------------
// Подпись release-сборки.
// Источники (по приоритету): переменные окружения CI -> keystore.properties -> debug-ключ.
// ---------------------------------------------------------------------------
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val releaseStoreFile: String? = System.getenv("KEYSTORE_PATH") ?: keystoreProps.getProperty("storeFile")
val releaseStorePassword: String? = System.getenv("KEYSTORE_PASSWORD") ?: keystoreProps.getProperty("storePassword")
val releaseKeyAlias: String? = System.getenv("KEY_ALIAS") ?: keystoreProps.getProperty("keyAlias")
val releaseKeyPassword: String? = System.getenv("KEY_PASSWORD") ?: keystoreProps.getProperty("keyPassword")
val hasReleaseKeystore = !releaseStoreFile.isNullOrBlank() && file(releaseStoreFile!!).exists()

// ---------------------------------------------------------------------------
// Версия приложения (SemVer, см. docs/RELEASING.md).
// 0.x: каждый крупный релиз → +minor (0.2.0, 0.3.0 …), фиксы между релизами → +patch,
// публичный релиз → 1.0.0. versionCode вычисляется из версии (с 0.8.2.1 — с местом под 4-й
// сервисный компонент): major·100000 + minor·1000 + patch·10 + hotfix. 0.8.2 → 8020 (было 802), 0.8.2.1 → 8021,
// 0.8.3 → 8030, 0.9.0 → 9000, 1.0.0 → 100000. Старая шкала (≤ 802) меньше новой — обновление поверх принимается.
// ---------------------------------------------------------------------------
val duoVersionName = "1.0.0"
val duoVersionCode: Int = duoVersionName.split(".").map { it.toInt() }.let { parts ->
    val (major, minor, patch) = parts
    val hotfix = parts.getOrElse(3) { 0 }
    major * 100_000 + minor * 1_000 + patch * 10 + hotfix
}

/** Короткий хеш коммита для экрана «О приложении» (из CI или из локального git). */
val gitSha: String = (System.getenv("GITHUB_SHA")?.take(7))
    ?: runCatching {
        val proc = ProcessBuilder("git", "rev-parse", "--short=7", "HEAD").directory(rootDir).start()
        proc.inputStream.bufferedReader().readText().trim().ifBlank { null }
    }.getOrNull()
    ?: "local"

android {
    namespace = "app.duo.home"
    // PR-7: compose 1.11.2 (BOM 2026.05.01, material3 1.4.0) требует compileSdk 36. targetSdk не трогаем.
    compileSdk = 36

    defaultConfig {
        applicationId = "app.duo.home"
        minSdk = 26
        targetSdk = 35
        versionCode = duoVersionCode
        versionName = duoVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }
        resValue("string", "app_name", "Duo")
        buildConfigField("String", "GIT_SHA", "\"$gitSha\"")
    }

    signingConfigs {
        // Общий debug-ключ (app/debug.keystore, PKCS12, пароль «android»): все тестовые сборки
        // из GitHub Actions подписаны одинаково, поэтому ставятся поверх предыдущих без удаления.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "duo-debug"
            keyPassword = "android"
            storeType = "PKCS12"
        }
        create("release") {
            if (hasReleaseKeystore) {
                storeFile = file(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                // Явный тип: keystore из секретов — PKCS12 (см. SETUP §4), не полагаемся
                // на дефолт JDK (на Temurin 17 он PKCS12, на старых — JKS).
                storeType = "PKCS12"
            }
        }
    }

    buildTypes {
        debug {
            // Debug и release могут стоять на телефоне одновременно.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            resValue("string", "app_name", "Duo Debug")
        }
        // Macrobenchmark (R9): копия release для замеров — R8 как в проде,
        // подпись debug (CI без release-ключей), fallback зависимостей на release.
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = if (hasReleaseKeystore) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES")
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    lint {
        // Текстовый отчёт для CI-аннотаций. Baseline не используется: на момент
        // внедрения (12.12.2026) — 0 ошибок (79 предупреждений не блокируют build);
        // любая новая ошибка уровня Error будет красным job'ом «Lint».
        textReport = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        freeCompilerArgs.add("-opt-in=kotlin.RequiresOptIn")
    }
}

dependencies {
    // AndroidX core
    // Glyph SDK (Glyph Developer Kit, com.nothing.ketchum) — световые паттерны Nothing Phone.
    implementation(files("libs/glyph-matrix-sdk-2.0.aar"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.activity.compose)

    // Compose + Material 3
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // Хранилище настроек, фоновые задачи, виджеты
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    // Биометрический сейф «Документов» (BiometricPrompt требует FragmentActivity — MainActivity её наследует)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment.ktx)

    // DI
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    // Coroutines / Serialization
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)

    // Firebase (Auth, Firestore с offline persistence, FCM)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)

    // Камера + ML Kit (сканирование QR приглашения, чеков, посылок)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.camera.mlkit.vision)
    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.zxing.core)
    implementation(libs.androidx.exifinterface)

    // Картинки и парсинг
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.jsoup)

    // Macrobenchmark (R9): профилировщик профилей — нужен библиотеке замеров
    implementation(libs.androidx.profileinstaller)

    // Тесты
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // Ф10: GeminiClient парсит ответ через org.json — в unit-тестах иначе
    // заглушка из android.jar возвращает null (unitTests.isReturnDefaultValues)
    testImplementation("org.json:json:20240303")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)

    // Baseline Profile (PR-8): генератор из :benchmark, результат — src/main/generated/baselineProfiles
    baselineProfile(project(":benchmark"))
}

// Detekt (Пакет C, шаг C3): поверх встроенного дефолта — только проектные конвенции
// в config/detekt/detekt.yml. Существующие нарушения закрыты baseline.xml:
// CI падает только на новых (maxIssues: 0). Снятие baseline — попутно при касании файлов.
detekt {
    buildUponDefaultConfig = true
    config.setFrom(files("$rootDir/config/detekt/detekt.yml"))
    baseline = file("$rootDir/config/detekt/baseline.xml")
}

dependencies {
    detektPlugins(libs.detekt.formatting)
}
