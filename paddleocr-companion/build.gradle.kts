import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

val localSigningProps = Properties().apply {
    val localPropsFile = rootProject.file("local.properties")
    if (localPropsFile.exists()) {
        localPropsFile.inputStream().use { load(it) }
    }
    val keystorePropsFile = rootProject.file("keystore.properties")
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}

fun resolveSigningParam(key: String): String? {
    val fromEnv = System.getenv(key)?.trim()
    if (!fromEnv.isNullOrEmpty()) return fromEnv
    val fromGradle = providers.gradleProperty(key).orNull?.trim()
    if (!fromGradle.isNullOrEmpty()) return fromGradle
    val fromLocal = localSigningProps.getProperty(key)?.trim()
    if (!fromLocal.isNullOrEmpty()) return fromLocal
    return null
}

val releaseStoreFilePath = resolveSigningParam("RELEASE_STORE_FILE")
val releaseStorePassword = resolveSigningParam("RELEASE_STORE_PASSWORD")
val releaseKeyAlias = resolveSigningParam("RELEASE_KEY_ALIAS")
val releaseKeyPassword = resolveSigningParam("RELEASE_KEY_PASSWORD")
val signingParamsProvided = mapOf(
    "RELEASE_STORE_FILE" to !releaseStoreFilePath.isNullOrEmpty(),
    "RELEASE_STORE_PASSWORD" to !releaseStorePassword.isNullOrEmpty(),
    "RELEASE_KEY_ALIAS" to !releaseKeyAlias.isNullOrEmpty(),
    "RELEASE_KEY_PASSWORD" to !releaseKeyPassword.isNullOrEmpty()
)
val anySigningParamProvided = signingParamsProvided.values.any { it }
val allSigningParamsProvided = signingParamsProvided.values.all { it }
val releaseKeystoreFile = releaseStoreFilePath?.let { path ->
    val direct = file(path)
    if (direct.isAbsolute) direct else rootProject.file(path)
}
if (anySigningParamProvided) {
    if (!allSigningParamsProvided) {
        val missing = signingParamsProvided.filterValues { !it }.keys.joinToString(", ")
        throw GradleException(
            "[PDF_FORGE_SIGNING] Incomplete companion release signing configuration. Missing: $missing. " +
                "Provide all four parameters or remove all of them for an unsigned local build."
        )
    }
    if (releaseKeystoreFile == null || !releaseKeystoreFile.isFile) {
        throw GradleException(
            "[PDF_FORGE_SIGNING] Release keystore file specified by RELEASE_STORE_FILE does not exist or is not a file."
        )
    }
}
val hasReleaseSigningConfig = allSigningParamsProvided && releaseKeystoreFile != null && releaseKeystoreFile.isFile

android {
    namespace = "com.harsh.pdfstudio.paddleocr"

    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = "com.harsh.pdfstudio.paddleocr"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val isBundleTask = gradle.startParameter.taskNames.any {
        it.contains("bundle", ignoreCase = true)
    }

    splits {
        abi {
            isEnable = !isBundleTask
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    packaging {
        jniLibs {
            excludes += "lib/x86/**"
        }
    }

    signingConfigs {
        if (hasReleaseSigningConfig) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            signingConfig = if (hasReleaseSigningConfig) {
                signingConfigs.getByName("release")
            } else {
                logger.lifecycle(
                    "[PDF_FORGE_SIGNING] Companion release signing credentials not configured " +
                        "(set RELEASE_STORE_FILE, RELEASE_STORE_PASSWORD, RELEASE_KEY_ALIAS, RELEASE_KEY_PASSWORD " +
                        "in env, Gradle properties, local.properties, or keystore.properties). " +
                        "Companion release APK will be UNSIGNED and NOT distributable."
                )
                null
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(project(":ocr-ipc-contract"))
    implementation(libs.appcompat)
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.23.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}
