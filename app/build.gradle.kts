plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
}

val supportedAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64")
val availablePrebuiltAbis = supportedAbis.filter { abi ->
  file("src/main/cpp/prebuilt/$abi/lib/libbaresip.a").exists()
}
val hasPrebuiltBaresip = availablePrebuiltAbis.isNotEmpty()

// Fail loudly if building a Release APK/AAB without native Baresip libraries
val isReleaseTask = gradle.startParameter.taskNames.any {
  it.contains("Release", ignoreCase = true)
}
if (isReleaseTask && !hasPrebuiltBaresip) {
  error("Missing prebuilt Baresip static libs in app/src/main/cpp/prebuilt/<abi>/lib/libbaresip.a. Run scripts/build_baresip_android.sh before building a Release binary.")
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.aerosip.ndqywa"
    minSdk = 26
    targetSdk = 36
    versionCode = 1
    versionName = "1.0.4"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    val expectedPlayCertSha256 = (
      System.getenv("PLAY_APP_SIGNING_SHA256")
        ?: (project.findProperty("PLAY_APP_SIGNING_SHA256") as? String)
        ?: ""
    ).trim().lowercase().replace(":", "").replace(" ", "")
      .replace("\\", "").replace("\"", "")
    buildConfigField("String", "EXPECTED_PLAY_CERT_SHA256", "\"$expectedPlayCertSha256\"")

    if (isReleaseTask && expectedPlayCertSha256.isEmpty()) {
      logger.warn("WARNING: PLAY_APP_SIGNING_SHA256 is empty — APK signature integrity checks are disabled for this Release build.")
    }

    if (hasPrebuiltBaresip) {
      ndk {
        abiFilters += availablePrebuiltAbis
      }
      externalNativeBuild {
        cmake {
          arguments += listOf("-DANDROID_STL=c++_static")
        }
      }
    }
  }

  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    val releaseExpectedPlayCertSha256 = (
      System.getenv("PLAY_APP_SIGNING_SHA256")
        ?: (project.findProperty("PLAY_APP_SIGNING_SHA256") as? String)
        ?: ""
    ).trim().lowercase().replace(":", "").replace(" ", "")
      .replace("\\", "").replace("\"", "")
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      ndk {
        debugSymbolLevel = "SYMBOL_TABLE"
      }
      if (hasPrebuiltBaresip) {
        externalNativeBuild {
          cmake {
            arguments += "-DEXPECTED_CERT_SHA256=$releaseExpectedPlayCertSha256"
          }
        }
      }
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      if (hasPrebuiltBaresip) {
        externalNativeBuild {
          cmake {
            arguments += "-DEXPECTED_CERT_SHA256="
          }
        }
      }
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  packaging {
    jniLibs {
      useLegacyPackaging = false
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }

  if (hasPrebuiltBaresip) {
    externalNativeBuild {
      cmake {
        path = file("src/main/cpp/CMakeLists.txt")
        version = "3.22.1"
      }
    }
  }
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation("com.google.firebase:firebase-messaging")
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.play.services.auth)
  implementation(libs.play.services.ads)
  implementation(libs.play.billing.ktx)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)
  testImplementation(libs.roborazzi.junit.rule)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
