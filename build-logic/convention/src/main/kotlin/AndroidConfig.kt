import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion

// AGP 9: CommonExtension perdeu os parametros de tipo e o defaultConfig; cada tipo de modulo
// tem a sua extensao, entao a configuracao comum e repetida para Application e Library.
internal fun ApplicationExtension.configureAndroidCommon() {
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        // Stubs do android.jar (Log, Base64, BitmapFactory...) retornam valores padrao
        // em testes JVM em vez de lancar "Method ... not mocked".
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}
internal fun LibraryExtension.configureAndroidCommon() {
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        // Stubs do android.jar (Log, Base64, BitmapFactory...) retornam valores padrao
        // em testes JVM em vez de lancar "Method ... not mocked".
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}
