plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.fanson.ime"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.fanson.ime"
        minSdk = 31
        targetSdk = 35
        versionCode = 33
        versionName = "0.9.0"
        testInstrumentationRunner = "com.fanson.ime.SmokeInstrumentation"
    }
    buildTypes {
        release {
            ndk {
                abiFilters += setOf("arm64-v8a", "armeabi-v7a")
            }
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = true }
    lint { abortOnError = true; warningsAsErrors = false }
    testOptions { unitTests.isReturnDefaultValues = false }
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        // Compress native libraries in the standalone APK. Keep Debug unchanged for emulators.
        variant.packaging.jniLibs.useLegacyPackaging.set(true)
    }
}

dependencies {
    implementation("com.alphacephei:vosk-android:0.3.75")
    implementation("net.java.dev.jna:jna:5.18.1@aar")
    testImplementation("junit:junit:4.13.2")
}
