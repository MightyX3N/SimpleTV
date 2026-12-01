plugins {
    id("com.android.application")
    kotlin("plugin.serialization")
}

val releaseStore = System.getenv("SIMPLETV_KEYSTORE")?.let { file(it) }

android {
    namespace = "io.github.mightyx3n.simpletv"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.mightyx3n.simpletv"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("SIMPLETV_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("SIMPLETV_VERSION") ?: "1.0.0-dev"
        buildConfigField("String", "UPDATE_REPO", "\"MightyX3N/SimpleTV\"")
    }

    signingConfigs {
        if (releaseStore != null && releaseStore.exists()) {
            create("release") {
                storeFile = releaseStore
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = "simpletv"
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    // Local emulator tests only: SIMPLETV_TEST_CA=1 lets a release build trust the test machine's proxy (src/debug, not in git)
    if (System.getenv("SIMPLETV_TEST_CA") == "1") sourceSets.getByName("release").res.directories.add("src/debug/res")
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures { buildConfig = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += setOf("META-INF/versions/9/OSGI-INF/MANIFEST.MF", "META-INF/*.kotlin_module", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
    }

    testOptions { unitTests.isReturnDefaultValues = true }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":core"))
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.11.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.11.1") // some free channels are DASH (.mpd)
    implementation("androidx.media3:media3-ui:1.11.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("com.flyfishxu:kadb:2.1.5")
}
