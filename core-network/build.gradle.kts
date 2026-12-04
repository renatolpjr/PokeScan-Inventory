import java.util.Properties

plugins {
    id("pokescan.android.library")
    alias(libs.plugins.kotlin.serialization)
}

// Chave da PokéWallet: local.properties (fora do Git) ou variável de ambiente no build.
// Nunca escreva a chave neste arquivo.
val pokeWalletApiKey: String = run {
    val file = rootProject.file("local.properties")
    val fromFile = if (file.exists()) {
        Properties().apply { file.inputStream().use { load(it) } }.getProperty("POKEWALLET_API_KEY")
    } else {
        null
    }
    (fromFile ?: System.getenv("POKEWALLET_API_KEY") ?: "").trim()
}

android {
    namespace = "br.com.pokescan.inventory.core.network"

    defaultConfig {
        buildConfigField("String", "POKEWALLET_API_KEY", "\"$pokeWalletApiKey\"")
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "LOG_HTTP", "true")
        }
        release {
            buildConfigField("boolean", "LOG_HTTP", "false")
        }
    }
    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
}
