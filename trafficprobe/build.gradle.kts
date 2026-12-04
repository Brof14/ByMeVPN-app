plugins {
    id("com.android.application")
    kotlin("android")
}

android {
    namespace = "com.bymevpn.trafficprobe"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.bymevpn.trafficprobe"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}
