import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.baselineprofile)
    alias(libs.plugins.roborazzi)
}

// The one switch for the real-time source: ./gradlew ... -Prealtime=fake
val realtimeSource = providers.gradleProperty("realtime").orElse("vbb")
val keystore = rootProject.file("keystore/keystore.properties")

android {
    namespace = "app.abfahrt"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "app.abfahrt"
        minSdk = 37
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        buildConfigField("String", "REALTIME", "\"${realtimeSource.get()}\"")
    }
    androidResources {
        localeFilters += "en"
        noCompress += "db"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    signingConfigs {
        if (keystore.exists()) {
            val p = Properties().apply { keystore.inputStream().use { load(it) } }
            create("local") {
                storeFile = rootProject.file("keystore/${p["file"]}")
                storePassword = p["password"] as String
                keyAlias = p["alias"] as String
                keyPassword = p["password"] as String
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("local")
        }
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // -Pfilm=true writes the frames of the animations to app/build/film
        unitTests.all {
            it.systemProperty("film", providers.gradleProperty("film").getOrElse("false"))
        }
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

baselineProfile {
    dexLayoutOptimization = true
    saveInSrc = true
}

roborazzi { outputDir = layout.projectDirectory.dir("src/test/screenshots") }

dependencies {
    implementation(project(":data"))
    implementation(project(":realtime"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.core.splashscreen)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.coroutines.android)
    implementation(libs.immutable)
    implementation(libs.glance.appwidget)
    implementation(libs.work.runtime)
    implementation(libs.profileinstaller)
    baselineProfile(project(":baselineprofile"))
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.test.ext.junit)
}
