import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// MugiVerse Community (phase 1). Isolated module, switched off by default, not yet linked into
// the app: the main app only talks to it through CommunityHost (see docs/COMMUNITY_HANDOFF.md).
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.kotlinxSerialization)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    android {
        namespace = "com.mugiverse.community"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        withHostTest { isIncludeAndroidResources = false }
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    sourceSets {
        all {
            languageSettings {
                optIn("androidx.compose.material3.ExperimentalMaterial3Api")
            }
        }
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(compose.materialIconsExtended)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation("io.ktor:ktor-client-core:${libs.versions.ktor.get()}")
            implementation("io.ktor:ktor-client-websockets:${libs.versions.ktor.get()}")
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
            // Passkeys for the owner and moderators (server-verified WebAuthn). Free, no account needed.
            implementation("androidx.credentials:credentials:1.5.0")
            implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
            // Friend codes as QR: ZXing (Apache-2.0). The scanner asks for the camera only when the
            // member taps "Scan"; typing the code is always available instead.
            implementation("com.google.zxing:core:3.5.3")
            implementation("com.journeyapps:zxing-android-embedded:4.3.0") { isTransitive = false }
            implementation(libs.androidx.activity.compose)
            // Screen sharing in Friends chats: WebRTC (BSD), the build maintained for Android apps.
            implementation("io.github.webrtc-sdk:android:150.7871.10")
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:${libs.versions.kotlinx.coroutines.get()}")
            implementation("io.ktor:ktor-client-mock:${libs.versions.ktor.get()}")
        }
    }
}

// Print each test result in CI logs (evidence for the handoff).
tasks.withType<Test>().configureEach {
    testLogging {
        events("passed", "failed", "skipped")
        showStandardStreams = false
    }
}
