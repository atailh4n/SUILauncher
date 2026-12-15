import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// AdMob IDs come from local.properties (untracked) so they are never hardcoded.
// Missing entries fall back to Google's official test IDs.
val localProperties = providers.fileContents(
    rootProject.layout.projectDirectory.file("local.properties"),
).asText

fun localProperty(name: String): String? =
    localProperties.orNull
        ?.let { text -> Properties().apply { load(text.reader()) }.getProperty(name) }

val admobAppId: String =
    localProperty("admob.appId") ?: "ca-app-pub-3940256099942544~3347511713"
val admobBannerUnitId: String =
    localProperty("admob.bannerUnitId") ?: "ca-app-pub-3940256099942544/6300978111"

android {
    namespace = "com.ataik.suilauncher"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.ataik.suilauncher"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "1.0.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    testImplementation(libs.junit)
}
