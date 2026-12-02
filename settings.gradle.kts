pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "pokescan_inventory"

include(
    ":app",
    ":core-common",
    ":core-model",
    ":core-database",
    ":core-datastore",
    ":core-network",
    ":core-security",
    ":core-testing",
    ":domain-inventory",
    ":data-inventory",
    ":data-catalog",
    ":feature-capture",
)

project(":feature-capture").projectDir = file("feature/feature-capture")
