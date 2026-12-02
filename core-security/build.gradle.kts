plugins {
    id("pokescan.android.library")
}

android {
    namespace = "br.com.pokescan.inventory.core.security"
}

dependencies {
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.core.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
}
