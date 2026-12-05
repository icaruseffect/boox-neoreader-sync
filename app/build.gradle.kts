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
        versionCode = 2
        versionName = "0.2-m3"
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

    lint {
        // Personal sideload only (spec §9 excludes Play distribution): the
        // Google Play "target API 33+" requirement does not apply, so keep the
        // deliberate targetSdk 32 for the Android 12 device instead of raising it.
        disable += "ExpiredTargetSdkVersion"
    }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    testImplementation("com.sun.net.httpserver:http:20070405")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:runner:1.5.2")
}
