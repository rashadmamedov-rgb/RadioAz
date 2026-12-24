import java.io.File

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val releaseStoreFilePath = System.getenv("RELEASE_STORE_FILE")
    ?: project.findProperty("releaseStoreFile") as String?
val releaseStorePassword = System.getenv("RELEASE_STORE_PASSWORD")
    ?: project.findProperty("releaseStorePassword") as String?
val releaseKeyAlias = System.getenv("RELEASE_KEY_ALIAS")
    ?: project.findProperty("releaseKeyAlias") as String?
val releaseKeyPassword = System.getenv("RELEASE_KEY_PASSWORD")
    ?: project.findProperty("releaseKeyPassword") as String?
val hasReleaseSigning = !releaseStoreFilePath.isNullOrBlank() &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank() &&
    File(releaseStoreFilePath).exists()

android {
    namespace = "com.radioaz.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.radioaz.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 373
        versionName = "3.0.73"
    }

    flavorDimensions += "channel"
    productFlavors {
        create("play") {
            dimension = "channel"
            buildConfigField("boolean", "ENABLE_CUSTOM_UPDATE_CHECK", "false")
            buildConfigField("boolean", "ALLOW_INSECURE_STREAM_SSL", "false")
        }
        create("direct") {
            dimension = "channel"
            buildConfigField("boolean", "ENABLE_CUSTOM_UPDATE_CHECK", "true")
            buildConfigField("boolean", "ALLOW_INSECURE_STREAM_SSL", "true")
        }
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("radioaz.keystore")
            storePassword = "radioaz2026"
            keyAlias = "radioaz"
            keyPassword = "radioaz2026"
        }
        create("release") {
            if (hasReleaseSigning) {
                storeFile = file(releaseStoreFilePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            } else {
                storeFile = file("radioaz.keystore")
                storePassword = "radioaz2026"
                keyAlias = "radioaz"
                keyPassword = "radioaz2026"
            }
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
        viewBinding = true
        buildConfig = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.viewpager2:viewpager2:1.1.0")

    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}
