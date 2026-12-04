pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.10.0"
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
    ":core-designsystem",
    ":core-model",
    ":core-database",
    ":core-datastore",
    ":core-network",
    ":core-security",
    ":core-testing",
    ":domain-inventory",
    ":domain-recognition",
    ":data-inventory",
    ":data-catalog",
    ":data-recognition",
    ":vision-opencv",
    ":vision-ocr",
    ":vision-embedding",
    ":vision-fallback",
    ":feature-capture",
    ":feature-inventory",
    ":feature-settings",
    ":feature-catalog",
)

project(":feature-capture").projectDir = file("feature/feature-capture")
project(":domain-recognition").projectDir = file("domain/domain-recognition")
project(":data-recognition").projectDir = file("data/data-recognition")
project(":vision-opencv").projectDir = file("vision/vision-opencv")
project(":vision-ocr").projectDir = file("vision/vision-ocr")
project(":vision-embedding").projectDir = file("vision/vision-embedding")
project(":vision-fallback").projectDir = file("vision/vision-fallback")

project(":feature-inventory").projectDir = file("feature/feature-inventory")
project(":feature-settings").projectDir = file("feature/feature-settings")
project(":feature-catalog").projectDir = file("feature/feature-catalog")
