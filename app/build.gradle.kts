import java.io.File

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.google.services)
    id("com.google.firebase.crashlytics")
    id("org.jetbrains.kotlin.plugin.compose")
}

// CI/production supplies these values through environment variables or local Gradle properties.
fun releaseValue(name: String): String? =
    providers.gradleProperty(name).orElse(providers.environmentVariable(name)).orNull
        ?.takeIf { it.isNotBlank() }

val releaseStore = releaseValue("NL_RELEASE_STORE_FILE")
val releaseStorePassword = releaseValue("NL_RELEASE_STORE_PASSWORD")
val releaseKeyAlias = releaseValue("NL_RELEASE_KEY_ALIAS")
val releaseKeyPassword = releaseValue("NL_RELEASE_KEY_PASSWORD")
val releaseSigningReady = listOf(releaseStore, releaseStorePassword, releaseKeyAlias, releaseKeyPassword).all { it != null }
// Configure only on trusted review machines. Never expose keystores to PR runners.
val reviewStore = releaseValue("NL_REVIEW_STORE_FILE")
val reviewPassword = releaseValue("NL_REVIEW_STORE_PASSWORD")
val reviewAlias = releaseValue("NL_REVIEW_KEY_ALIAS")
val reviewKeyPassword = releaseValue("NL_REVIEW_KEY_PASSWORD")
val reviewValues = listOf(reviewStore, reviewPassword, reviewAlias, reviewKeyPassword)
val reviewReady = reviewValues.all { it != null }
require(reviewReady || reviewValues.all { it == null }) { "Incomplete NL_REVIEW signing configuration" }
val configuredPushOrigin = releaseValue("NL_PUSH_BACKEND_ORIGIN")?.trim()?.trimEnd('/') ?: ""
val validPushOrigin = configuredPushOrigin.matches(Regex("https://[A-Za-z0-9.-]+(:[0-9]+)?"))
require(configuredPushOrigin.isEmpty() || validPushOrigin) { "NL_PUSH_BACKEND_ORIGIN must be an HTTPS origin without a path." }

android {
    namespace = "com.example.unilink"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.unilink"
        minSdk = 24
        targetSdk = 36
        versionCode = releaseValue("NL_VERSION_CODE")?.toInt() ?: 36
        versionName = releaseValue("NL_VERSION_NAME") ?: "4.5"
        buildConfigField("String", "PUSH_BACKEND_ORIGIN", "\"$configuredPushOrigin\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (reviewReady) {
            create("reviewKey") {
                storeFile = rootProject.file(requireNotNull(reviewStore))
                storePassword = reviewPassword
                keyAlias = reviewAlias
                keyPassword = reviewKeyPassword
            }
        }
        if (releaseSigningReady) {
            create("production") {
                storeFile = file(releaseStore!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }
    buildTypes {
        debug {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
        }
        create("campusReview") {
            initWith(getByName("release"))
            isDebuggable = false
            signingConfig = signingConfigs.getByName(if (reviewReady) "reviewKey" else "debug")
            versionNameSuffix = "-campus-review"
            matchingFallbacks += listOf("release")
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("debug")
            ndk { debugSymbolLevel = "FULL" }
            if (releaseSigningReady) signingConfig = signingConfigs.getByName("production")
        }
    }
    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += "META-INF/**"
        }
    }
    lint {
        checkReleaseBuilds = true
        abortOnError = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
        compose = true
    }
}

// Prevent producing a release artifact with debug signing or an unset notification backend.
val verifyProductionRelease = tasks.register("verifyProductionRelease") {
    val isSigningReady = releaseSigningReady
    val storePath = releaseStore ?: ""
    val isValidPush = validPushOrigin
    val currentVersionCode = releaseValue("NL_VERSION_CODE")?.toIntOrNull() ?: 0
    val requireProductionCheck = releaseValue("NL_REQUIRE_PRODUCTION_CHECK") == "true"

    doLast {
        if (isSigningReady || requireProductionCheck) {
            check(isSigningReady && File(storePath).isFile) {
                "Configure NL_RELEASE_STORE_FILE, NL_RELEASE_STORE_PASSWORD, NL_RELEASE_KEY_ALIAS and NL_RELEASE_KEY_PASSWORD."
            }
            check(isValidPush) { "Configure NL_PUSH_BACKEND_ORIGIN with the verified production HTTPS origin." }
            check(currentVersionCode > 36) {
                "Set NL_VERSION_CODE above the checked-in version (and above your last published release)."
            }
        } else {
            logger.warn("Building release artifact with local debug signing (production credentials not configured).")
        }
    }
}
tasks.configureEach {
    if (name in setOf("preReleaseBuild", "packageRelease", "bundleRelease", "assembleRelease", "signReleaseBundle")) {
        dependsOn(verifyProductionRelease)
    }
}

dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.androidx.viewpager2)
    implementation(libs.googleid)
    implementation(libs.material)
    implementation(libs.coil)
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation(libs.biometric)
    implementation(libs.play.services.maps)
    implementation(libs.swiperefreshlayout)

    // Jetpack Compose
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Firebase
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation("com.google.firebase:firebase-functions")
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.storage)
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.installations)
    implementation(libs.firebase.appcheck.playintegrity)
    implementation(libs.firebase.appcheck.debug)
    implementation(libs.play.integrity)

    // Lifecycle & KTX
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.play.services.ads)
    implementation(libs.play.services.location)
    implementation(libs.webrtc)
    implementation(libs.googleai)

    // CameraX (1.4.1+ officially compiled with 16 KB page alignment for Android 15+)
    val cameraVersion = "1.4.1"
    implementation("androidx.camera:camera-core:$cameraVersion")
    implementation("androidx.camera:camera-camera2:$cameraVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraVersion")
    implementation("androidx.camera:camera-view:$cameraVersion")

    // Retrofit & Gson Networking
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("com.google.code.gson:gson:2.11.0")

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
