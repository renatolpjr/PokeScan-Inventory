plugins {
    id("pokescan.kotlin.jvm")
}

dependencies {
    implementation(libs.kotlinx.coroutines.core)
    api(libs.javax.inject)
    testImplementation(libs.junit)
    testImplementation(libs.truth)
}
