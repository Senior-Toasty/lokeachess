plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}

// Robolectric otherwise downloads its Android SDK jars from Maven while the tests run, which
// makes the suite depend on Maven Central being up. CI pre-fetches them with
// scripts/fetch_robolectric_sdks.sh and passes this property so the tests use the local copy.
val robolectricDependencyDir: String? =
    providers.gradleProperty("lokeachess.robolectricDependencyDir").orNull

subprojects {
    tasks.withType<Test>().configureEach {
        if (robolectricDependencyDir != null) {
            systemProperty("robolectric.offline", "true")
            systemProperty("robolectric.dependency.dir", robolectricDependencyDir)
        }
    }
}
