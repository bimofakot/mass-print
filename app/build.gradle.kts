import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.StringReader
import java.util.Properties

val versionPropsText = providers
  .fileContents(rootProject.layout.projectDirectory.file("version.properties"))
  .asText
  .get()
val versionProps = Properties().apply { load(StringReader(versionPropsText)) }

val appVersionMajor = versionProps.getProperty("VERSION_MAJOR")?.trim()?.toInt()
  ?: error("VERSION_MAJOR tidak ditemukan di version.properties")
val appVersionMinor = versionProps.getProperty("VERSION_MINOR")?.trim()?.toInt()
  ?: error("VERSION_MINOR tidak ditemukan di version.properties")
val appVersionPatch = versionProps.getProperty("VERSION_PATCH")?.trim()?.toInt()
  ?: error("VERSION_PATCH tidak ditemukan di version.properties")
val appVersionBuild = versionProps.getProperty("VERSION_BUILD")?.trim()?.toInt() ?: 0

val computedVersionCode =
  (appVersionMajor * 1_000_000) +
    (appVersionMinor * 10_000) +
    (appVersionPatch * 100) +
    appVersionBuild
val computedVersionName = "$appVersionMajor.$appVersionMinor.$appVersionPatch"

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
}

android {
  namespace = "com.massbim.massprint"
  compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

  defaultConfig {
    applicationId = "com.massbim.massprint"
    minSdk = 26
    targetSdk = 37
    versionCode = computedVersionCode
    versionName = computedVersionName
  }

  // Keep debugConfig and release signingConfigs safe for both local and CI/AI Studio builds.
  signingConfigs {
    create("release") {
      val keystorePath =
        System.getenv("KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
          ?: System.getenv("SIGNING_STORE_FILE")?.takeIf { it.isNotBlank() }
          ?: System.getenv("KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
          ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword =
        System.getenv("SIGNING_STORE_PASSWORD")?.takeIf { it.isNotBlank() }
          ?: System.getenv("STORE_PASSWORD")
      keyAlias =
        System.getenv("SIGNING_KEY_ALIAS")?.takeIf { it.isNotBlank() }
          ?: "upload"
      keyPassword =
        System.getenv("SIGNING_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
          ?: System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      signingConfig =
        if (rootProject.file("debug.keystore").exists()) {
          signingConfigs.getByName("debugConfig")
        } else {
          signingConfigs.getByName("debug")
        }
    }
  }

  compileOptions {
    isCoreLibraryDesugaringEnabled = true
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures {
    compose = true
  }

  testOptions {
    unitTests {
      isIncludeAndroidResources = true
    }
  }

  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

kotlin {
  compilerOptions {
    jvmTarget.set(JvmTarget.JVM_17)
  }
}

dependencies {
  implementation(libs.massbim.core.common)
  implementation(libs.massbim.core.update)
  coreLibraryDesugaring(libs.desugar.jdk.libs.nio)

  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.foundation)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material3.windowsize)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.ui.tooling.preview)
  debugImplementation(libs.androidx.compose.ui.tooling)

  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.core.splashscreen)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.exifinterface)
  implementation(libs.androidx.webkit)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.compose)
  implementation(libs.kotlinx.coroutines.android)

  testImplementation(libs.junit)
  testImplementation(libs.androidx.core)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
}
