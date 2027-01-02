import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ksp)
}

// Where reports from the app go. Everyone can see it. Set it in gradle.properties.
val reportEmail = providers.gradleProperty("backrow.reportEmail").getOrElse("").trim()

// The upload key for Google Play. This file stays on your computer. See play-store/README.md.
val keystoreFile = rootProject.file("keystore.properties")
val keystore = Properties().apply { if (keystoreFile.isFile) keystoreFile.inputStream().use(::load) }

android {
    namespace = "com.aman4india.backrow"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.aman4india.backrow"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        buildConfigField("String", "REPORT_EMAIL", "\"$reportEmail\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystoreFile.isFile) create("release") {
            fun setting(name: String) = keystore.getProperty(name)?.trim().orEmpty()
                .ifEmpty { error("$name is missing in keystore.properties.") }
            storeFile = rootProject.file(setting("storeFile"))
            storePassword = setting("storePassword")
            keyAlias = setting("keyAlias")
            keyPassword = setting("storePassword")
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

// Stops a release that Play would refuse, or whose reports would go nowhere.
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    val email = reportEmail
    val hasKey = keystoreFile.isFile
    doFirst {
        check('@' in email) { "Set backrow.reportEmail in gradle.properties before building a release." }
        check(hasKey) { "Make an upload key and keystore.properties before building a release. See play-store/README.md." }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    
    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    // Room
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    implementation(libs.kotlinx.coroutines.play.services)

    // Nearby Connections (P2P) - Fixed reference
    implementation(libs.google.play.services.nearby)

    // Encrypted messages over public relays
    implementation(libs.okhttp)
    implementation(libs.secp256k1.android)

    // Friend codes. Scans without Google Play or internet.
    implementation(libs.zxing.embedded)

    // Image Loading - Fixed reference
    implementation(libs.coil.compose)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.secp256k1.jvm)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}