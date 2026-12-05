plugins {
    id("com.android.application")
    kotlin("android")
}
android {
    namespace = "com.icaruseffect.booxsync"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.icaruseffect.booxsync"
        minSdk = 26
        targetSdk = 32
        versionCode = 1
        versionName = "0.1-m1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.sun.net.httpserver:http:20070405")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:runner:1.5.2")
}
