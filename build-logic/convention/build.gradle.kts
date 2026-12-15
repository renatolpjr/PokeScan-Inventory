plugins {
    `kotlin-dsl`
}

group = "br.com.pokescan.buildlogic"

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

dependencies {
    compileOnly("com.android.tools.build:gradle:9.5.3")
    compileOnly("org.jetbrains.kotlin:kotlin-gradle-plugin:2.2.10")
    compileOnly("com.google.dagger:hilt-android-gradle-plugin:2.59.2")
    compileOnly("com.google.devtools.ksp:com.google.devtools.ksp.gradle.plugin:2.3.15")
}

gradlePlugin {
    plugins {
        register("androidLibrary") {
            id = "pokescan.android.library"
            implementationClass = "AndroidLibraryConventionPlugin"
        }
        register("androidApplication") {
            id = "pokescan.android.application"
            implementationClass = "AndroidApplicationConventionPlugin"
        }
        register("compose") {
            id = "pokescan.compose"
            implementationClass = "ComposeConventionPlugin"
        }
        register("hilt") {
            id = "pokescan.hilt"
            implementationClass = "HiltConventionPlugin"
        }
        register("ksp") {
            id = "pokescan.ksp"
            implementationClass = "KspConventionPlugin"
        }
        register("kotlinJvm") {
            id = "pokescan.kotlin.jvm"
            implementationClass = "KotlinJvmConventionPlugin"
        }
    }
}
