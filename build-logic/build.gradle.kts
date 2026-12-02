plugins {
    `kotlin-dsl`
}

kotlin {
    jvmToolchain(17)
}

subprojects {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
