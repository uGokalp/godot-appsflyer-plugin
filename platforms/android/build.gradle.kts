plugins {
    id("com.android.library") version "8.6.1"
    id("org.jetbrains.kotlin.android") version "2.1.21"
}

android {
    namespace = "com.orhapps.godot.appsflyer"
    compileSdk = 36
    defaultConfig {
        minSdk = 24
        consumerProguardFiles("consumer-rules.pro")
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
    compileOnly("org.godotengine:godot:4.7.2.stable")
    // The game's export adds both at the versions in android_export_plugin.gd.
    compileOnly("com.appsflyer:af-android-sdk:7.0.4")
    compileOnly("com.appsflyer:af-android-sdk-base:7.0.2")
    testImplementation("junit:junit:4.13.2")
}
