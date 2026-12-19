plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val releaseStoreFilePath: String? = System.getenv("LOKEACHESS_RELEASE_STORE_FILE")?.takeIf { it.isNotBlank() }
val releaseStorePassword: String? = System.getenv("LOKEACHESS_RELEASE_STORE_PASSWORD")?.takeIf { it.isNotBlank() }
val releaseKeyAlias: String? = System.getenv("LOKEACHESS_RELEASE_KEY_ALIAS")?.takeIf { it.isNotBlank() }
val releaseKeyPassword: String? = System.getenv("LOKEACHESS_RELEASE_KEY_PASSWORD")?.takeIf { it.isNotBlank() }

val hasReleaseSigningConfig: Boolean =
    releaseStoreFilePath != null &&
        releaseStorePassword != null &&
        releaseKeyAlias != null &&
        releaseKeyPassword != null

val debugKeystoreFile = rootProject.file("debug.keystore")
val hasCustomDebugKeystore = debugKeystoreFile.exists()

val releaseVersionCode: Int? = providers.gradleProperty("lokeachess.versionCode").orNull?.toIntOrNull()
val releaseVersionName: String? = providers.gradleProperty("lokeachess.versionName").orNull?.takeIf { it.isNotBlank() }

android {
    namespace = "com.lokeachess.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.lokeachess.app"
        minSdk = 24
        targetSdk = 35
        versionCode = releaseVersionCode ?: 1
        versionName = releaseVersionName ?: "0.1.0"

        // The Rust core and both Stockfish builds only exist for these ABIs, and every device
        // that can run the app (minSdk 24) is 32-bit ARM or newer. Dropping the dead ABIs also
        // removes the mips/armeabi/x86 copies of JNA's libjnidispatch.so that nothing can load.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    signingConfigs {
        if (hasCustomDebugKeystore) {
            create("debugConfig") {
                storeFile = debugKeystoreFile
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
        if (hasReleaseSigningConfig) {
            create("release") {
                storeFile = file(releaseStoreFilePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            if (hasCustomDebugKeystore) {
                signingConfig = signingConfigs.getByName("debugConfig")
            }
            versionNameSuffix = "-debug"
            isMinifyEnabled = false
        }

        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigningConfig) {
                signingConfig = signingConfigs.getByName("release")
            }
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
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    sourceSets {
        getByName("main") {
            assets.srcDirs(rootProject.file("assets"))
        }
    }

    androidResources {
        // The catalogs are already xz-compressed; deflating them again saves nothing.
        noCompress += "xz"
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    lint {
        abortOnError = true
        checkDependencies = true
    }
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:navigation"))
    implementation(project(":core:rust"))
    implementation(project(":core:stockfish"))
    implementation(project(":core:chess"))
    implementation(project(":core:database"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    // Only for the tests: they build the same Room database the app ships with, in memory.
    testImplementation(libs.androidx.room.runtime)
    testImplementation(libs.androidx.test.core)
}
