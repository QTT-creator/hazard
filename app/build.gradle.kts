plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.qin.hazard"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.qin.hazard"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        viewBinding = true
    }
    androidResources {
        noCompress += listOf("tflite", "onnx")
    }
}

tasks.named("preBuild") {
    val aar = layout.projectDirectory.file("libs/onnxruntime-android-1.32.0.aar")
    doFirst {
        check(aar.asFile.exists()) {
            "ONNX Runtime AAR is missing: run scripts/fetch_assets.ps1 (Windows) or scripts/fetch_assets.sh (WSL/macOS/Linux) first."
        }
    }
}

dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.litert)
    // ONNX Runtime 以本地 AAR 引入（Maven Central 国内下载不稳定）
    implementation(files("libs/onnxruntime-android-1.32.0.aar"))
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}