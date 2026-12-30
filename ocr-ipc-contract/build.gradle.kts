plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.harsh.pdfstudio.ocr.ipc"

    compileSdk {
        version = release(36)
    }

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        aidl = true
    }
}

dependencies {
    implementation(libs.appcompat)
    testImplementation(libs.junit)
}
