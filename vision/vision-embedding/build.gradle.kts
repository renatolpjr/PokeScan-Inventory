plugins {
    id("pokescan.android.library")
    id("pokescan.hilt")
    id("pokescan.ksp")
}

android {
    namespace = "br.com.pokescan.inventory.vision.embedding"

    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        val mediaPipeEnabled = providers.environmentVariable("MEDIAPIPE_EMBEDDER_ENABLED")
            .orElse("true")
            .get()
            .toBoolean()
        buildConfigField("boolean", "MEDIAPIPE_EMBEDDER_ENABLED", mediaPipeEnabled.toString())
    }
}

dependencies {
    implementation(project(":domain-recognition"))
    implementation(libs.mediapipe.tasks.vision)
    implementation(libs.hilt.android)

    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
}
