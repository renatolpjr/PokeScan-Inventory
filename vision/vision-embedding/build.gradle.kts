plugins {
    id("pokescan.android.library")
    id("pokescan.hilt")
    id("pokescan.ksp")
}

android {
    namespace = "br.com.pokescan.inventory.vision.embedding"
}

dependencies {
    implementation(project(":domain-recognition"))
    implementation(libs.mediapipe.tasks.vision)
    implementation(libs.hilt.android)

    ksp(libs.hilt.compiler)
}
