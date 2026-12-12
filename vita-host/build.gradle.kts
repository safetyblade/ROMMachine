plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val upstream = file(requireNotNull(providers.gradleProperty("cartdeckVitaHostDir").orNull))
val androidSource = upstream.resolve("android/app/src/main")
val sdlSource = upstream.resolve("external/sdl/android-project/app/src/main/java")
require(androidSource.resolve("java/org/vita3k/emulator/Emulator.java").isFile)
require(sdlSource.resolve("org/libsdl/app/SDLActivity.java").readText().contains("package dev.prestwich.cartdeck.vita.sdl;"))

android {
    namespace = "org.vita3k.emulator"
    compileSdk = 35
    defaultConfig { minSdk = 23 }
    buildFeatures {
        buildConfig = true
        compose = true
    }
    sourceSets.getByName("main") {
        java.srcDirs(androidSource.resolve("java"), sdlSource)
        res.srcDir(androidSource.resolve("res"))
    }
    kotlinOptions { jvmTarget = "17" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.core:core:1.12.0")
    implementation("androidx.core:core-google-shortcuts:1.1.0")
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("com.getkeepsafe.relinker:relinker:1.4.5")
    implementation(platform("androidx.compose:compose-bom:2025.04.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("io.coil-kt:coil-compose:2.7.0")
}
