plugins {
    id("pokescan.android.application")
    id("pokescan.compose")
    id("pokescan.hilt")
    id("pokescan.ksp")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "br.com.pokescan.inventory"

    defaultConfig {
        applicationId = "br.com.pokescan.inventory"
        versionCode = 1
        versionName = "1.0"

        // OpenCV e MediaPipe trazem .so para várias ABIs; empacotar só as de
        // aparelhos reais (ARM) reduz bastante o APK. Para emulador x86_64,
        // rode com -PincludeX86=true.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            if (project.findProperty("includeX86") == "true") {
                abiFilters += "x86_64"
            }
        }
    }

    androidResources {
        // MediaPipe faz memory-map do modelo: ele não pode ser comprimido no APK.
        noCompress += "tflite"
    }

    // Assinatura de release lida de variáveis de ambiente / gradle.properties do usuário
    // (nunca versionadas). Sem elas, o assembleRelease gera um APK não assinado.
    val releaseStoreFile = providers.gradleProperty("POKESCAN_STORE_FILE")
        .orElse(providers.environmentVariable("POKESCAN_STORE_FILE")).orNull
    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = providers.gradleProperty("POKESCAN_STORE_PASSWORD")
                    .orElse(providers.environmentVariable("POKESCAN_STORE_PASSWORD")).orNull
                keyAlias = providers.gradleProperty("POKESCAN_KEY_ALIAS")
                    .orElse(providers.environmentVariable("POKESCAN_KEY_ALIAS")).orNull
                keyPassword = providers.gradleProperty("POKESCAN_KEY_PASSWORD")
                    .orElse(providers.environmentVariable("POKESCAN_KEY_PASSWORD")).orNull
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
}

dependencies {
    implementation(project(":core-common"))
    implementation(project(":core-designsystem"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(project(":core-database"))
    implementation(project(":domain-inventory"))
    implementation(project(":data-inventory"))
    implementation(project(":feature-capture"))
    implementation(project(":feature-inventory"))
    implementation(project(":feature-settings"))
    implementation(project(":feature-catalog"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    // Coil 3 só carrega imagens por URL (TCGdex) com um módulo de rede presente.
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.hilt.android)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)

    ksp(libs.hilt.compiler)
    ksp(libs.androidx.hilt.compiler)
}
