import org.jetbrains.kotlin.gradle.dsl.KotlinJvmOptions

plugins {
    id("com.android.library")
    id("kotlin-android")
    id("kotlin-kapt")
    id("kotlinx-serialization")
}

android {
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:runner:1.5.0")

    implementation(project(":retrograde-util"))
    implementation(project(":lemuroid-touchinput"))

    api(deps.libs.androidx.lifecycle.commonJava8)

    implementation(deps.libs.arch.work.runtime)
    implementation(deps.libs.arch.work.runtimeKtx)
    implementation(deps.libs.androidx.appcompat.appcompat)
    implementation(deps.libs.androidx.leanback.leanbackPreference)
    implementation(deps.libs.androidx.ktx.collection)
    implementation(deps.libs.androidx.ktx.core)
    implementation(deps.libs.androidx.ktx.coreKtx)
    implementation(deps.libs.androidx.fragment.fragment)
    implementation(deps.libs.androidx.fragment.ktx)
    implementation(deps.libs.androidx.activity.activity)
    implementation(deps.libs.androidx.activity.activityKtx)
    implementation(deps.libs.androidx.ktx.coreKtx)
    implementation(deps.libs.androidx.paging.common)
    implementation(deps.libs.androidx.paging.runtime)
    implementation(deps.libs.androidx.room.common)
    implementation(deps.libs.androidx.room.runtime)
    implementation(deps.libs.androidx.room.ktx)
    implementation(deps.libs.androidx.room.paging)
    implementation(deps.libs.androidx.documentfile)
    implementation("me.zhanghai.android.libarchive:library:1.1.6")
    implementation(deps.libs.dagger.android.core)
    implementation(deps.libs.dagger.android.support)
    implementation(deps.libs.okHttp3)
    implementation(deps.libs.okio)
    implementation(deps.libs.retrofit)
    implementation(deps.libs.kotlin.serialization)
    implementation(deps.libs.kotlin.serializationJson)
    implementation(deps.libs.harmony)
    implementation(deps.libs.material)
    implementation(deps.libs.kotlinxCoroutinesAndroid)
    implementation(deps.libs.flowPreferences)

    kapt(deps.libs.androidx.room.compiler)
}

android {
    buildFeatures { buildConfig = true }
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Suspended by owner. Keep the registry, native payload and existing storage intact.
        val ps3Active = false
        buildConfigField("String", "SUSPENDED_SYSTEM", if (ps3Active) "\"\"" else "\"ps3\"")
        resValue("bool", "cartdeck_ps3_active", ps3Active.toString())
        val nativeSystems = providers.gradleProperty("cartdeckNativeSystems").orElse("").get()
        require(nativeSystems.split(",").all { it in setOf("", "dc", "gc", "ps2", "wii", "xbox", "xbox360") })
        buildConfigField("String", "NATIVE_SYSTEMS", "\"$nativeSystems\"")
        val nativeHostVersion = providers.gradleProperty("cartdeckLibretroDroidVersion").orElse("0.14.0").get()
        require(nativeHostVersion.matches(Regex("[A-Za-z0-9._-]+")))
        buildConfigField("String", "NATIVE_HOST_VERSION", "\"$nativeHostVersion\"")
        javaCompileOptions {
            annotationProcessorOptions {
                argument("room.schemaLocation", "$projectDir/schemas")
            }
        }
    }
    namespace = "com.swordfish.lemuroid.lib"
    kotlinOptions {
        this as KotlinJvmOptions
        jvmTarget = "17"
    }
}
