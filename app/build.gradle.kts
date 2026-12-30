import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Local release signing only. keystore.properties and the keystore live outside git (see .gitignore).
// CI passes signing material through environment variables populated from GitHub Secrets so no
// password file is ever written into the workspace.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}
val envKeystorePath = System.getenv("EARPHONE_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
val hasLocalKeystore = keystorePropertiesFile.exists()

android {
    namespace = "com.zhangbin1027.earphoneannouncer"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.zhangbin1027.earphoneannouncer"
        minSdk = 29
        targetSdk = 35
        versionCode = 16
        versionName = "1.3.4"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        if (hasLocalKeystore || envKeystorePath != null) {
            create("release") {
                if (envKeystorePath != null) {
                    storeFile = file(envKeystorePath)
                    storePassword = System.getenv("EARPHONE_KEYSTORE_PASSWORD").orEmpty()
                    keyAlias = System.getenv("EARPHONE_KEY_ALIAS").orEmpty()
                    keyPassword = System.getenv("EARPHONE_KEY_PASSWORD").orEmpty()
                } else {
                    storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                    storePassword = keystoreProperties.getProperty("storePassword")
                    keyAlias = keystoreProperties.getProperty("keyAlias")
                    keyPassword = keystoreProperties.getProperty("keyPassword")
                }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Unsigned when no local keystore.properties exists (e.g. CI), signed for local release builds.
            signingConfig = signingConfigs.findByName("release")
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
    // Local/offline release packaging must not depend on downloading lint runtime artifacts.
    // Debug lint is a real gate (local scripts/verify.ps1 and CI): lint errors fail the build.
    lint {
        checkReleaseBuilds = false
        abortOnError = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.datastore.preferences)

    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}
