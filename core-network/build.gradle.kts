plugins {
    id("pokescan.android.library")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "br.com.pokescan.inventory.core.network"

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
