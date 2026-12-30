import java.io.File
import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// ---------------------------------------------------------------------------
// Release signing (optional — only configured when key material is supplied).
//
// GitHub Actions provides these through environment variables / secrets:
//   SIGNING_KEYSTORE_PATH     path to the decoded keystore file (outside git)
//   SIGNING_STORE_PASSWORD    keystore password
//   SIGNING_KEY_ALIAS         key alias (swiftfile)
//   SIGNING_KEY_PASSWORD      key password (same as store password for PKCS12)
//   SIGNING_STORE_TYPE        optional, defaults to PKCS12
//
// Locally you can create a git-ignored `keystore.properties` in the repo root:
//   storeFile=/absolute/path/to/swiftfile-release.jks
//   storePassword=***
//   keyAlias=swiftfile
//   keyPassword=***
//   storeType=PKCS12
//
// When neither source is present the release build type stays unsigned and the
// debug build type keeps working exactly as before.
// ---------------------------------------------------------------------------
val keystoreProperties = Properties()
val keystorePropertiesFile = rootProject.file("keystore.properties")
if (keystorePropertiesFile.exists()) {
    FileInputStream(keystorePropertiesFile).use { keystoreProperties.load(it) }
}

fun signingSetting(envName: String, propertyName: String): String? =
    System.getenv(envName)?.trim()?.takeIf { it.isNotEmpty() }
        ?: keystoreProperties.getProperty(propertyName)?.trim()?.takeIf { it.isNotEmpty() }

val signingKeystorePath: String? = signingSetting("SIGNING_KEYSTORE_PATH", "storeFile")
val signingStorePassword: String? = signingSetting("SIGNING_STORE_PASSWORD", "storePassword")
val signingKeyAlias: String? = signingSetting("SIGNING_KEY_ALIAS", "keyAlias")
val signingKeyPassword: String? = signingSetting("SIGNING_KEY_PASSWORD", "keyPassword")
val signingStoreType: String = signingSetting("SIGNING_STORE_TYPE", "storeType") ?: "PKCS12"
val releaseSigningReady: Boolean =
    signingKeystorePath != null &&
        signingStorePassword != null &&
        signingKeyAlias != null &&
        signingKeyPassword != null

android {
    namespace = "com.swiftfile.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.swiftfile.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        if (releaseSigningReady) {
            create("release") {
                val candidate = File(signingKeystorePath!!)
                storeFile = if (candidate.isAbsolute) candidate else rootProject.file(signingKeystorePath)
                storePassword = signingStorePassword
                keyAlias = signingKeyAlias
                keyPassword = signingKeyPassword
                storeType = signingStoreType
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (releaseSigningReady) {
                signingConfig = signingConfigs.getByName("release")
            }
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
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

if (releaseSigningReady) {
    logger.lifecycle("SwiftFile: release signing enabled (alias '${signingKeyAlias}', keystore '${signingKeystorePath}').")
} else {
    logger.lifecycle("SwiftFile: release signing not configured — release APK will be unsigned.")
}

dependencies {
    // Material 3 (Material You) + Compose BOM keeps every Compose library in sync
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
