plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "ru.aquastop.zeissler"
    compileSdk = 35

    defaultConfig {
        applicationId = "ru.aquastop.zeissler"
        minSdk = 23
        targetSdk = 35
        versionCode = 6
        versionName = "5.4"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
}
