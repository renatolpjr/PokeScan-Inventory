plugins {
    id("pokescan.kotlin.jvm")
}

dependencies {
    implementation(project(":core-model"))
    implementation(project(":core-common"))
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
}
