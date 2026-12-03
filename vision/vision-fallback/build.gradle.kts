plugins {
    id("pokescan.android.library")
    id("pokescan.hilt")
    id("pokescan.ksp")
}

android {
    namespace = "br.com.pokescan.inventory.vision.fallback"
    // A API key do Gemini NÃO é embutida no APK: é lida em runtime do SecretStore.
}

dependencies {
    implementation(project(":domain-recognition"))
    implementation(project(":core-model"))
    implementation(project(":core-security"))
    implementation(project(":core-datastore"))
    implementation(libs.hilt.android)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
}
