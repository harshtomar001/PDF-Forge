plugins {
    id("com.android.dynamic-feature")
}

android {
    namespace = "com.harsh.pdfstudio.paddleocr.feature"

    compileSdk {
        version = release(36)
    }

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("playStore") {
            dimension = "distribution"
        }
        create("website") {
            dimension = "distribution"
        }
    }

    packaging {
        jniLibs {
            excludes += "lib/x86/**"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(project(":app"))
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.23.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation(libs.junit)
}
