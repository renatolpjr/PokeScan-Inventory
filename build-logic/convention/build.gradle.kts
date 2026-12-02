plugins {
    `kotlin-dsl`
}

group = "br.com.pokescan.buildlogic"

kotlin {
    jvmToolchain(17)
}

dependencies {
    compileOnly("com.android.tools.build:gradle:8.7.3")
    compileOnly("org.jetbrains.kotlin:kotlin-gradle-plugin:2.1.0")
    compileOnly("com.google.dagger:hilt-android-gradle-plugin:2.53.1")
    compileOnly("com.google.devtools.ksp:com.google.devtools.ksp.gradle.plugin:2.1.0-1.0.29")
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
