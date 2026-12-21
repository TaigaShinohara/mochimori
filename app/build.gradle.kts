import java.util.Properties
import java.security.KeyStore
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Restore the dedicated key from 1Password before building.
val signingKeyFile = rootProject.file(".local/mochimori.keystore")
val signingPropsFile = rootProject.file(".local/signing.properties")
if (!signingKeyFile.isFile || !signingPropsFile.isFile) {
    throw GradleException("Restore the MochiMori signing key from 1Password before building.")
}
val signingProps = Properties().apply {
    signingPropsFile.inputStream().use { load(it) }
}
val expectedCertSha256 = "4704296c16d11c68ada58f78c22b37300caec6c4f343c94803c906e2bceb6e0a"
val actualCertSha256 = KeyStore.getInstance("PKCS12").run {
    signingKeyFile.inputStream().use { load(it, signingProps.getProperty("storePassword").toCharArray()) }
    val cert = getCertificate(signingProps.getProperty("keyAlias"))
        ?: throw GradleException("MochiMori signing key alias not found.")
    MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02x".format(it) }
}
if (actualCertSha256 != expectedCertSha256) {
    throw GradleException("MochiMori signing certificate does not match the expected fingerprint.")
}

android {
    namespace = "com.taigashinohara.mochimori"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.taigashinohara.mochimori"
        minSdk = 26
        targetSdk = 35
        versionCode = 52
        versionName = "0.4.19"
        // Keep only Japanese and English strings; strips 70+ unused Material/AndroidX locales.
        // (PR #2 used androidResources.localeFilters, which needs AGP 8.8+; this
        // project is on AGP 8.7.3, so the equivalent resConfigs is used instead.)
        resConfigs("ja", "en")
    }

    signingConfigs {
        create("persistent") {
            storeFile = signingKeyFile
            storePassword = signingProps.getProperty("storePassword")
            keyAlias = signingProps.getProperty("keyAlias")
            keyPassword = signingProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("persistent")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.getByName("persistent")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
}

android {
    testOptions {
        // Robolectric needs the merged resources to launch the activity.
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    // Material Design 3 (Views): Theme.Material3, Navigation Bar, Material
    // Button/Card/Switch, Dynamic Colors. Resolved through the local mirror
    // on the author's build VM (see settings.gradle.kts).
    implementation("com.google.android.material:material:1.12.0")
    testImplementation("junit:junit:4.13.2")
    // Pre-delivery UI verification on the JVM (no emulator in the build VM):
    // Robolectric launches the real activity; Roborazzi screenshots it.
    // Same recipe as the sibling apps (Migakeru). See docs/UI_VERIFICATION.md.
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.40.0")
    // roborazzi-junit-rule is deliberately NOT used: in 1.40 the rule's
    // CaptureType requires an Espresso ViewInteraction captureRoot, which
    // does not fit plain Robolectric + a real activity (measured
    // 2026-11-23). The tests call the core captureRoboImage(view, file,
    // options) directly instead. See MainActivityScreenTest.
}

// In this build VM, loopback TCP via IPv6 is intercepted and breaks the
// Gradle test worker; force IPv4 for the test JVM.
tasks.withType<Test>().configureEach {
    jvmArgs("-Djava.net.preferIPv4Stack=true")
    // 1280m (sibling apps use 1536m): this VM's memory is shared by every
    // app chat's builds, and the larger test JVM kept drawing the OOM
    // killer during the 2026-11-23 rollout; 1280m is enough here.
    maxHeapSize = "1280m"
    // Robolectric resolves its android-all runtime at test time; the test
    // JVM has no usable network here, so point it at the pre-downloaded
    // jar in .local/robolectric-deps/ (offline mode).
    systemProperty("robolectric.offline", "true")
    systemProperty(
        "robolectric.dependency.dir",
        rootProject.file(".local/robolectric-deps").absolutePath,
    )
    // Deterministic screenshots: pin the timezone (the sandbox clock is
    // fixed, so time-dependent rendering is identical on every run).
    systemProperty("user.timezone", "Asia/Tokyo")
    // Roborazzi: verify against goldens by default; re-record with
    // ROBORAZZI_RECORD=1 in the environment.
    val record = System.getenv("ROBORAZZI_RECORD") == "1"
    systemProperty("roborazzi.test.record", record.toString())
    systemProperty("roborazzi.test.verify", (!record).toString())
}
