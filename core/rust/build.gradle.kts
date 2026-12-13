plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

val uniffiOutDir = layout.buildDirectory.dir("generated/uniffi/kotlin").get().asFile
val hasUniffiBindings = uniffiOutDir.exists() &&
    uniffiOutDir.walkTopDown().any { it.isFile && it.extension == "kt" }
val requireRust = System.getenv("LOKEACHESS_REQUIRE_RUST")?.equals("true", ignoreCase = true) == true

if (requireRust && !hasUniffiBindings) {
    throw GradleException(
        "LOKEACHESS_REQUIRE_RUST=true but UniFFI Kotlin bindings were not found in $uniffiOutDir. " +
            "Run ./scripts/build_rust_android.sh before invoking Gradle.",
    )
}

android {
    namespace = "com.lokeachess.core.rust"
    compileSdk = 35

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

    sourceSets {
        getByName("main") {
            if (hasUniffiBindings) {
                kotlin.srcDir(uniffiOutDir)
                kotlin.srcDir("src/uniffiMain/kotlin")
            } else {
                kotlin.srcDir("src/uniffiUnavailable/kotlin")
            }
        }
    }
}

dependencies {
    implementation("net.java.dev.jna:jna:${libs.versions.jna.get()}@aar")
    implementation(libs.androidx.annotation)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
