plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

val requiredAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64")
val jniLibsDir = file("src/main/jniLibs")
val requireStockfish = System.getenv("LOKEACHESS_REQUIRE_STOCKFISH")?.equals("true", ignoreCase = true) == true

if (requireStockfish) {
    val missingAbis = requiredAbis.filter { abi ->
        !file("src/main/jniLibs/$abi/libstockfish.so").isFile
    }
    if (missingAbis.isNotEmpty()) {
        throw GradleException(
            "LOKEACHESS_REQUIRE_STOCKFISH=true but libstockfish.so is missing for ABI(s): " +
                "${missingAbis.joinToString(", ")} under $jniLibsDir. " +
                "Run ./scripts/build_stockfish_android.sh before invoking Gradle.",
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
