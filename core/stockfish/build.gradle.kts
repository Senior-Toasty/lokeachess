plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

val requiredAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64")
val requiredLibraries = listOf("libstockfish.so", "libfairy_stockfish.so")
val jniLibsDir = file("src/main/jniLibs")
val requireStockfish = System.getenv("LOKEACHESS_REQUIRE_STOCKFISH")?.equals("true", ignoreCase = true) == true

if (requireStockfish) {
    val missing = requiredAbis.flatMap { abi ->
        requiredLibraries
            .filterNot { library -> file("src/main/jniLibs/$abi/$library").isFile }
            .map { library -> "$abi/$library" }
    }
    if (missing.isNotEmpty()) {
        throw GradleException(
            "LOKEACHESS_REQUIRE_STOCKFISH=true but engine binaries are missing: " +
                "${missing.joinToString(", ")} under $jniLibsDir. " +
                "Run both scripts/build_stockfish_android.sh and " +
                "scripts/build_fairy_stockfish_android.sh before invoking Gradle.",
        )
    }
}

android {
    namespace = "com.lokeachess.core.stockfish"
    compileSdk = 35

    defaultConfig {
        minSdk = 24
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
    implementation(libs.androidx.annotation)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
