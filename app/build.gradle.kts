plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.nyaw216.autotranslate"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "io.github.nyaw216.autotranslate"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "0.0.1"
        // Model AI hanya dijalankan di HP asli dan emulator 64-bit.
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        // sherpa-onnx dan onnxruntime sama-sama membawa libonnxruntime.so untuk 32-bit, dan 32-bit tidak kita pakai.
        jniLibs.excludes += listOf("lib/x86/**", "lib/armeabi-v7a/**")
    }
}

dependencies {
    // Diunduh dan diperiksa oleh scripts/pustaka.sh. Versi static-link, supaya tidak bentrok dengan onnxruntime di bawah.
    implementation(files("libs/sherpa-onnx-static-link-onnxruntime-2.0.4.aar"))
    implementation(libs.onnxruntime.android)
    implementation(libs.litertlm)
    implementation(libs.mlkit.translate)
    implementation(libs.mlkit.ocr.latin)
    implementation(libs.mlkit.ocr.japanese)
    implementation(libs.mlkit.ocr.korean)
    implementation(libs.mlkit.ocr.chinese)
    implementation(libs.mlkit.languageid)
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.onnxruntime.desktop)
}
