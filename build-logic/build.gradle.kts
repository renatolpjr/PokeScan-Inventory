plugins {
    `kotlin-dsl`
}

// Sem jvmToolchain(17): exigiria um JDK 17 instalado num local que o Gradle detecte, o que
// quebrava o sync no Android Studio (que usa o JDK embutido, 21+). Compila com o JDK que roda
// o Gradle e gera bytecode Java 17.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

subprojects {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
