plugins {
    id("pokescan.android.library")
    id("pokescan.hilt")
    id("pokescan.ksp")
}

android {
    namespace = "br.com.pokescan.inventory.vision.fallback"
}

dependencies {
    implementation(project(":domain-recognition"))
    implementation(project(":core-model"))
    implementation(project(":core-security"))
    implementation(project(":core-datastore"))
    implementation(libs.hilt.android)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)

    ksp(libs.hilt.compiler)
}
