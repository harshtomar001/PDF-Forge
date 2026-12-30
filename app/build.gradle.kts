import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    id("com.google.gms.google-services")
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
            "[PDF_FORGE_SIGNING] Incomplete release signing configuration. Missing: $missing. " +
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
    namespace = "com.harsh.pdfstudio"

    ndkVersion = "28.2.13676358"

    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = "com.harsh.pdfstudio"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        val apkUrl = resolveSigningParam("PADDLEOCR_COMPANION_APK_URL") ?: ""
        val apkSha256 = resolveSigningParam("PADDLEOCR_COMPANION_APK_SHA256") ?: ""
        val arm64Url = resolveSigningParam("PADDLEOCR_COMPANION_ARM64_APK_URL") ?: ""
        val arm64Sha256 = resolveSigningParam("PADDLEOCR_COMPANION_ARM64_APK_SHA256") ?: ""
        val armeabiUrl = resolveSigningParam("PADDLEOCR_COMPANION_ARMEABI_V7A_APK_URL") ?: ""
        val armeabiSha256 = resolveSigningParam("PADDLEOCR_COMPANION_ARMEABI_V7A_APK_SHA256") ?: ""
        val x8664Url = resolveSigningParam("PADDLEOCR_COMPANION_X86_64_APK_URL") ?: ""
        val x8664Sha256 = resolveSigningParam("PADDLEOCR_COMPANION_X86_64_APK_SHA256") ?: ""
        val playUrl = resolveSigningParam("PADDLEOCR_PLAY_STORE_URL") ?: ""
        buildConfigField("String", "PADDLEOCR_COMPANION_APK_URL", "\"${apkUrl.replace("\"", "\\\"")}\"")
        buildConfigField("String", "PADDLEOCR_COMPANION_APK_SHA256", "\"${apkSha256.replace("\"", "\\\"")}\"")
        buildConfigField("String", "PADDLEOCR_COMPANION_ARM64_APK_URL", "\"${arm64Url.replace("\"", "\\\"")}\"")
        buildConfigField("String", "PADDLEOCR_COMPANION_ARM64_APK_SHA256", "\"${arm64Sha256.replace("\"", "\\\"")}\"")
        buildConfigField("String", "PADDLEOCR_COMPANION_ARMEABI_V7A_APK_URL", "\"${armeabiUrl.replace("\"", "\\\"")}\"")
        buildConfigField("String", "PADDLEOCR_COMPANION_ARMEABI_V7A_APK_SHA256", "\"${armeabiSha256.replace("\"", "\\\"")}\"")
        buildConfigField("String", "PADDLEOCR_COMPANION_X86_64_APK_URL", "\"${x8664Url.replace("\"", "\\\"")}\"")
        buildConfigField("String", "PADDLEOCR_COMPANION_X86_64_APK_SHA256", "\"${x8664Sha256.replace("\"", "\\\"")}\"")
        buildConfigField("String", "PADDLEOCR_PLAY_STORE_URL", "\"${playUrl.replace("\"", "\\\"")}\"")
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("playStore") {
            dimension = "distribution"
            isDefault = true
            buildConfigField("String", "PADDLEOCR_DISTRIBUTION_ROUTE", "\"play_store\"")
        }
        create("website") {
            dimension = "distribution"
            buildConfigField("String", "PADDLEOCR_DISTRIBUTION_ROUTE", "\"website\"")
        }
    }

    dynamicFeatures += setOf(":paddleocr_feature")

    val isBundleTask = gradle.startParameter.taskNames.any {
        it.contains("bundle", ignoreCase = true) || it.contains("install", ignoreCase = true)
    }

    splits {
        abi {
            isEnable = !isBundleTask && dynamicFeatures.isEmpty()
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
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = if (hasReleaseSigningConfig) {
                signingConfigs.getByName("release")
            } else {
                logger.lifecycle(
                    "[PDF_FORGE_SIGNING] Release signing credentials not configured " +
                        "(set RELEASE_STORE_FILE, RELEASE_STORE_PASSWORD, RELEASE_KEY_ALIAS, RELEASE_KEY_PASSWORD " +
                        "in env, Gradle properties, local.properties, or keystore.properties). " +
                        "Release APK/AAB artifacts will be UNSIGNED and NOT distributable."
                )
                null
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }



}


dependencies {
    implementation(project(":ocr-ipc-contract"))
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.constraintlayout)
    implementation(libs.navigation.fragment)
    implementation(libs.navigation.ui)
    implementation("com.github.bumptech.glide:glide:4.16.0")
    implementation(libs.recyclerview)
    implementation(libs.cardview)
    implementation(libs.collection.jvm)
    annotationProcessor("com.github.bumptech.glide:compiler:4.16.0")
    implementation("com.github.chrisbanes:PhotoView:2.3.0")
    implementation("androidx.viewpager2:viewpager2:1.0.0")
    implementation(platform("com.google.firebase:firebase-bom:34.12.0"))
    implementation("com.google.firebase:firebase-database")
    implementation("com.google.firebase:firebase-analytics")
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.code.gson:gson:2.10.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.mlkit:text-recognition-devanagari:16.0.1")
    implementation("com.github.harshtomar001:VertlixUtils:v1.0.11")
    implementation("com.microsoft.signalr:signalr:7.0.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("com.google.android.flexbox:flexbox:3.0.0")
    implementation("com.github.Dimezis:BlurView:version-2.0.6")
    implementation(libs.androidx.room.runtime)
    annotationProcessor(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime)

    implementation("androidx.credentials:credentials:1.6.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.6.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.2.1")
    implementation("com.google.android.play:feature-delivery:2.1.0")







    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.work.testing)
}
