plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

// The pipeline writes transit.json next to transit.db. The hash names the unpacked copy on the device.
val transitInfo = providers.fileContents(layout.projectDirectory.file("src/main/assets/transit.json")).asText
fun info(key: String) = transitInfo.map { Regex("\"$key\": \"([^\"]+)\"").find(it)!!.groupValues[1] }

android {
    namespace = "app.abfahrt.data"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        minSdk = 37
        buildConfigField("String", "TRANSIT_SHA256", "\"${info("sha256").get()}\"")
        buildConfigField("String", "TRANSIT_BUILD_DATE", "\"${info("build_date").get()}\"")
    }
    buildFeatures { buildConfig = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
    sourceSets["test"].resources.directories.add("../tools/build-transit/shared")
}

dependencies {
    api(libs.coroutines.core)
    implementation(libs.serialization.json)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.test.ext.junit)
}
