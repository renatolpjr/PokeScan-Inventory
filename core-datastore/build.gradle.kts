plugins {
    id("pokescan.android.library")
}

android {
    namespace = "br.com.pokescan.inventory.core.datastore"
}

dependencies {
    implementation(project(":core-model"))
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
}
