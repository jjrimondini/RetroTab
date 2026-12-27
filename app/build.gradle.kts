import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Release signing key: keystore.properties lives in the project root and is excluded from git.
// Every update must be signed with the same key, otherwise Android will not install it over the old one.
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}

android {
    namespace = "com.retrotab"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.retrotab"
        minSdk = 29
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    packaging {
        // The libretro cores are extracted to disk so their path can be passed to LibretroDroid.
        jniLibs.useLegacyPackaging = true
    }
}

kotlin { jvmToolchain(17) }

val coresDir = layout.projectDirectory.dir("src/main/jniLibs/arm64-v8a")
val pspAssets = layout.projectDirectory.file("src/main/assets/PPSSPP.zip")
val checkCores by tasks.registering {
    doLast {
        val required = listOf(
            "libmgba_libretro_android.so",
            "libgambatte_libretro_android.so",
            "libmupen64plus_next_gles3_libretro_android.so",
            "libdesmume_libretro_android.so",
            "libcitra_libretro_android.so",
            "libppsspp_libretro_android.so",
        )
        val missing = required.filterNot { coresDir.file(it).asFile.exists() }
        if (missing.isNotEmpty()) {
            throw GradleException("Missing cores: $missing. Run scripts/fetch-cores.ps1 first")
        }
        if (!pspAssets.asFile.exists()) throw GradleException("PPSSPP.zip is missing. Run scripts/fetch-cores.ps1 first")
    }
}
tasks.named("preBuild") { dependsOn(checkCores) }

// No fallback to the debug key: an APK signed with a different key would not update over the installed app.
val checkReleaseSigning by tasks.registering {
    doLast {
        if (!keystorePropsFile.exists()) {
            throw GradleException(
                "keystore.properties is missing: release builds must be signed with the RetroTab key. See the Building section of the README"
            )
        }
        val store = file(keystoreProps.getProperty("storeFile") ?: "")
        if (!store.exists()) throw GradleException("Signing key not found: $store. See the Building section of the README")
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(checkReleaseSigning) }

dependencies {
    implementation(project(":libretrodroid"))
    implementation(libs.radialgamepad)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.kotlinx.coroutines.android)
}
