plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.abfahrt.realtime"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 37 }
    testOptions { unitTests.isIncludeAndroidResources = true }
    sourceSets["test"].resources.directories.add("fixtures")
    sourceSets["test"].resources.directories.add("openapi")
}

dependencies {
    api(project(":data"))
    implementation(libs.okhttp)
    implementation(libs.serialization.json)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.test.ext.junit)
    testImplementation(libs.okhttp.mockwebserver)
}
