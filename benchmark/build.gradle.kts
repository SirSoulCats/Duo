plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.kotlin.android)
}

// Macrobenchmark (план R9/§13): com.android.test-модуль — тесты производительности
// против варианта :app named "benchmark" (см. app/build.gradle.kts).
// Запуск: ./gradlew :benchmark:connectedBenchmarkAndroidTest (нужен эмулятор/устройство).
android {
    namespace = "app.duo.home.benchmark"
    compileSdk = 35

    defaultConfig {
        // Макрос нужны API 23+ по библиотеке; ставим с запасом под требования lib.
        minSdk = 28
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Эмулятор даёт шумные числа — без подавления библиотека ОТКАЗЫВАЕТСЯ
        // измерять (ERROR: EMULATOR). Числа с эмулятора — только трендовый сигнал,
        // «до/после» сравнивать на одном и том же устройстве (§13).
        testInstrumentationRunnerArguments["androidx.benchmark.suppressErrors"] = "EMULATOR"
    }

    targetProjectPath = ":app"
    experimentalProperties["android.experimental.self-instrumenting"] = true

    buildTypes {
        // Имя варианта = имя задачи: connectedBenchmarkAndroidTest.
        // Целевое приложение — НЕ debuggable (иначе библиотека откажется измерять),
        // тестовый APK подписывается debug-ключом.
        create("benchmark") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

androidComponents {
    // Только вариант benchmark: debug/release-варианты тест-модуля не создаём,
    // чтобы корневой connectedDebugAndroidTest не пытался их выполнить.
    beforeVariants(selector().withBuildType("debug")) { it.enable = false }
    beforeVariants(selector().withBuildType("release")) { it.enable = false }
}

dependencies {
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.androidx.junit)
}
