plugins {
    id("pokescan.kotlin.jvm")
}

dependencies {
    implementation(project(":core-model"))
    implementation(project(":core-common"))
    implementation(libs.kotlinx.coroutines.core)
    implementation("javax.inject:javax.inject:1")

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
}
