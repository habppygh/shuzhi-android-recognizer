plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.habppygh.shuzhi.recognizer"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.habppygh.shuzhi.recognizer"
        minSdk = 24
        targetSdk = 32
        versionCode = 1
        versionName = "0.1.0-smoke"
        ndk {
            // MuMu 实测 ABI：x86_64；先只打包 x86_64 以控制 APK 体积。
            abiFilters += listOf("x86_64")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation("org.opencv:opencv:5.1.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    testLogging {
        events("passed", "failed", "skipped")
        showStandardStreams = true
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}