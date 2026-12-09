plugins {
    id("pokescan.android.library")
    id("pokescan.hilt")
    id("pokescan.ksp")
}

android {
    namespace = "br.com.pokescan.inventory.vision.ocr"
}

dependencies {
    implementation(project(":domain-recognition"))
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.text.recognition.japanese)
    implementation(libs.mlkit.text.recognition.chinese)
    implementation(libs.hilt.android)
    implementation(libs.kotlinx.coroutines.core)

    ksp(libs.hilt.compiler)
}
