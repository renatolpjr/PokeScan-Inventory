plugins {
    id("pokescan.android.library")
    id("pokescan.hilt")
    id("pokescan.ksp")
}

android {
    namespace = "br.com.pokescan.inventory.data.recognition"
}

dependencies {
    implementation(project(":domain-recognition"))
    implementation(project(":domain-inventory"))
    implementation(project(":core-common"))
    implementation(project(":core-model"))
    implementation(project(":core-database"))
    implementation(project(":core-datastore"))
    implementation(project(":core-network"))
    implementation(project(":core-security"))
    implementation(project(":data-catalog"))
    implementation(project(":vision-opencv"))
    implementation(project(":vision-ocr"))
    implementation(project(":vision-embedding"))
    implementation(project(":vision-fallback"))

    implementation(libs.hilt.android)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.core)

    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.datastore.preferences)
}
