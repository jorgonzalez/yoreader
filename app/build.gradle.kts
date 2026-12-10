import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// --- Versioning -------------------------------------------------------------------
// versionName and versionCode are set by hand at each release in defaultConfig below
// (see CHANGELOG.md), written as literals so F-Droid can read them from the source at
// each tag. versionCode is major * 10000 + minor * 100 + patch (0.16.0 -> 1600); the
// changelog for each is in fastlane/metadata/android/en-US/changelogs/<versionCode>.txt.
// The commit id comes from git, so each build says what code it is ("unknown" without git).

fun git(vararg args: String): String? = try {
    providers.exec {
        commandLine("git", *args)
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim().takeIf { it.isNotEmpty() }
} catch (e: Exception) {
    null
}

val gitCommit = (git("rev-parse", "--short", "HEAD") ?: "unknown") +
    if (git("status", "--porcelain") != null) "-dirty" else ""

// --- Release signing --------------------------------------------------------------
// The key lives outside the repository. local.properties (git-ignored) points to a
// properties file with storeFile, storePassword, keyAlias and keyPassword. Without
// it, release builds are produced unsigned (and can't be installed).
val signingProps: Properties? = run {
    val local = Properties()
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use(local::load)
    val path = local.getProperty("yoreader.signing.properties") ?: return@run null
    val file = file(path)
    if (!file.exists()) return@run null
    Properties().apply { file.inputStream().use(::load) }
}

android {
    namespace = "com.yoreader.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.yoreader.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1600
        versionName = "0.16.0"
        buildConfigField("String", "GIT_COMMIT", "\"$gitCommit\"")
    }

    signingConfigs {
        if (signingProps != null) {
            create("release") {
                storeFile = file(signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    // APK names: yoreader-0.2.0.apk (release), yoreader-0.2.0-debug.apk (debug).
    @Suppress("DEPRECATION")
    applicationVariants.all {
        val variant = this
        outputs.all {
            val suffix = if (variant.buildType.name == "release") "" else "-${variant.buildType.name}"
            (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl).outputFileName =
                "yoreader-${variant.versionName}$suffix.apk"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // No Google-encrypted list of dependencies in the APK or bundle: only Google Play
    // can read it, and F-Droid flags it.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.okhttp)

    // Nostr keys and signatures (secp256k1, as in Bitcoin): ACINQ's bindings to libsecp256k1.
    implementation(libs.secp256k1.kmp)
    implementation(libs.secp256k1.jni.android)
    // "Clean up": main-content extraction from web pages.
    implementation(libs.readability4j)
    implementation(libs.jsoup)
    // MediaSessionCompat and the media notification style, for read-aloud controls.
    implementation(libs.androidx.media)

    testImplementation(libs.junit)
    testImplementation(libs.secp256k1.jni.jvm)
    testImplementation(libs.okhttp.mockwebserver) // a fake Nostr relay
    // Real XmlPullParser for JVM unit tests (android.jar only has stubs).
    testImplementation(libs.kxml2)
    // Real org.json for JVM unit tests (sync file), same reason.
    testImplementation(libs.org.json)
}
