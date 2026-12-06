import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
}

// AirSlice releases follow SemVer (MAJOR.MINOR.PATCH). Development builds cut
// by CI pass -PappVersionName=1.3.9-dev.N so every development APK carries its
// exact version label; the checked-in default stays the next release version.
val airSliceVersionName = project.findProperty("appVersionName") as String? ?: "1.3.10"

android {
    namespace = "com.abasing.airslice"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.abasing.airslice"
        minSdk = 26
        targetSdk = 37
        versionCode = 14
        versionName = airSliceVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Type-safe Build Configuration & Secrets
        buildConfigField("String", "COOKIE_NAME", "\"airslice_session\"")
        buildConfigField("int", "DEFAULT_SERVER_PORT", "8080")
        buildConfigField("String", "CPU_WAKELOCK_TAG", "\"AirSlice:ServerCpuWakeLock\"")
        buildConfigField("String", "WIFI_LOCK_TAG", "\"AirSlice:ServerWifiLock\"")
        buildConfigField("String", "NOTIFICATION_CHANNEL_ID", "\"airslice_server_channel\"")
        buildConfigField("int", "NOTIFICATION_ID", "1001")
    }

    // Signing material comes from the repository secrets in CI (see
    // .github/workflows/release.yml). The ANDROID_* environment names are
    // authoritative, the older unprefixed names stay supported for local
    // builds, and keystore.properties remains the manual fallback.
    val keystoreFileEnv = System.getenv("ANDROID_KEYSTORE_FILE")
        ?: System.getenv("KEYSTORE_FILE")
    val storePasswordEnv = System.getenv("ANDROID_KEYSTORE_PASSWORD")
        ?: System.getenv("KEYSTORE_PASSWORD")
    val keyAliasEnv = System.getenv("ANDROID_KEY_ALIAS")
        ?: System.getenv("KEY_ALIAS")
    val keyPasswordEnv = System.getenv("ANDROID_KEY_PASSWORD")
        ?: System.getenv("KEY_PASSWORD")

    val keystorePropertiesFile = rootProject.file("keystore.properties").takeIf { it.exists() }
        ?: project.file("keystore.properties").takeIf { it.exists() }
    val keystoreProperties = Properties().apply {
        if (keystorePropertiesFile != null) {
            load(keystorePropertiesFile.inputStream())
        }
    }

    fun resolveKeystoreFile(): File? {
        if (!keystoreFileEnv.isNullOrEmpty()) {
            val f = file(keystoreFileEnv)
            if (f.exists()) return f
        }
        val propPath = keystoreProperties.getProperty("storeFile")
        if (!propPath.isNullOrEmpty()) {
            val f = file(propPath)
            if (f.exists()) return f
            val rf = rootProject.file(propPath)
            if (rf.exists()) return rf
        }
        val defaultFile = file("release.keystore")
        return if (defaultFile.exists()) defaultFile else null
    }

    signingConfigs {
        create("release") {
            val keystoreFile = resolveKeystoreFile()
            if (keystoreFile != null) {
                storeFile = keystoreFile
                storePassword = storePasswordEnv
                    ?: keystoreProperties.getProperty("storePassword")
                    ?: ""
                keyAlias = keyAliasEnv
                    ?: keystoreProperties.getProperty("keyAlias")
                    ?: ""
                keyPassword = keyPasswordEnv
                    ?: keystoreProperties.getProperty("keyPassword")
                    ?: ""
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            resValue("string", "app_name", "AirSlice")
            // Development builds must carry the real signature whether CI
            // cuts assembleDebug or assembleRelease: sign debug builds with
            // the release key whenever the signing material is available.
            if (resolveKeystoreFile() != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            resValue("string", "app_name", "AirSlice")
            val keystoreFile = resolveKeystoreFile()
            signingConfig = if (keystoreFile != null) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "src/main/keepRules/rules.keep"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.android.compiler)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)

    implementation(libs.zxing.core)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    // Media3 playback engine for Guest Mode (hardware HEVC/AV1 decode, no software fallback)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.session)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
