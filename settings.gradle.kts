pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
    resolutionStrategy {
        eachPlugin {
            // Detekt 1.23.8: маркера в Gradle Plugin Portal нет («plugin was not found») —
            // резолвим имплементацию плагина напрямую из Maven Central.
            if (requested.id.id == "io.gitlab.artifacts.detekt") {
                useModule("io.gitlab.artifacts:detekt-gradle-plugin:${requested.version}")
            }
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Duo"
include(":app")
include(":benchmark")
