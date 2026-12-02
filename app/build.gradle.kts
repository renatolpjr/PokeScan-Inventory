plugins {
    id("pokescan.android.application")
    id("pokescan.compose")
    id("pokescan.hilt")
    id("pokescan.ksp")
}

android {
    namespace = "br.com.pokescan.inventory"

    defaultConfig {
        applicationId = "br.com.pokescan.inventory"
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
}

dependencies {
    implementation(project(":core-common"))
    implementation(project(":core-database"))
    implementation(project(":domain-inventory"))
    implementation(project(":data-inventory"))
    implementation(project(":feature-capture"))
    implementation(project(":feature-inventory"))
    implementation(project(":feature-settings"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.hilt.android)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)

    ksp(libs.hilt.compiler)
    ksp(libs.androidx.hilt.compiler)
}
