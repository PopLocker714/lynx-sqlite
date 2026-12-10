plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.kapt")
}

android {
    namespace = "com.sigx.sqlite"
    compileSdk = 35
    defaultConfig {
        minSdk = 23
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
}

dependencies {
    implementation("androidx.sqlite:sqlite-bundled:2.5.2")
    compileOnly("org.lynxsdk.lynx:lynx:3.9.0")
    compileOnly("androidx.annotation:annotation:1.8.1")
    kapt("org.lynxsdk.lynx:lynx-processor:3.9.0")
}
