plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kover)
}

private data class ReleaseVersion(
    val versionCode: Int,
    val versionName: String
)

private val stableReleaseTagPattern =
    Regex("""^v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$""")

private fun releaseVersionFromTag(tag: String): ReleaseVersion {
    val match = stableReleaseTagPattern.matchEntire(tag)
        ?: throw GradleException("Release tag must use stable SemVer format vMAJOR.MINOR.PATCH.")
    val (majorText, minorText, patchText) = match.destructured
    val major = majorText.toIntOrNull()
    val minor = minorText.toIntOrNull()
    val patch = patchText.toIntOrNull()
    if (major == null || minor == null || patch == null ||
        major !in 0..2_098 || minor !in 0..999 || patch !in 0..999
    ) {
        throw GradleException("Release tag components exceed the supported Android version-code range.")
    }

    val versionCode = 1_000_000L + major * 1_000_000L + minor * 1_000L + patch
    if (versionCode > 2_100_000_000L) {
        throw GradleException("Release tag exceeds Android's maximum supported versionCode.")
    }
    return ReleaseVersion(
        versionCode = versionCode.toInt(),
        versionName = "$major.$minor.$patch"
    )
}

private val releaseTag = providers.gradleProperty("releaseTag").orNull
private val releaseVersion = releaseTag?.let(::releaseVersionFromTag)

android {
    namespace = "com.ryanmorrisroe.lyriamp"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.ryanmorrisroe.lyriamp"
        minSdk = 36
        targetSdk = 37
        versionCode = releaseVersion?.versionCode ?: 1
        versionName = releaseVersion?.versionName ?: "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val releaseKeystore = file("release.jks")
    if (releaseKeystore.exists()) {
        signingConfigs {
            create("release") {
                storeFile = releaseKeystore
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (releaseKeystore.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
            optimization {
                enable = true
                packageScope = setOf("androidx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
        managedDevices {
            localDevices {
                create("ciDevice") {
                    device = "Pixel 6"
                    apiLevel = 36
                    systemImageSource = "aosp"
                    testedAbi = "x86_64"
                }
            }
        }
    }
}

kover {
    currentProject {
        createVariant("core") {
            add("debug")
        }
    }
    reports {
        variant("core") {
            filters {
                includes {
                    classes(
                        "com.ryanmorrisroe.lyriamp.data.lms.*",
                        "com.ryanmorrisroe.lyriamp.data.receiver.*",
                        "com.ryanmorrisroe.lyriamp.data.persistence.*",
                        "com.ryanmorrisroe.lyriamp.feature.connection.ConnectionViewModel",
                        "com.ryanmorrisroe.lyriamp.feature.library.HomeViewModel*",
                        "com.ryanmorrisroe.lyriamp.feature.library.LibraryCategory",
                        "com.ryanmorrisroe.lyriamp.feature.library.LibraryLocation",
                        "com.ryanmorrisroe.lyriamp.feature.library.LibraryUiState",
                        "com.ryanmorrisroe.lyriamp.feature.library.LibraryViewModel*",
                        "com.ryanmorrisroe.lyriamp.feature.library.LmsLibrary*PagingSource"
                    )
                }
                excludes {
                    classes(
                        "com.ryanmorrisroe.lyriamp.data.persistence.AndroidKeystoreCredentialCipher*",
                        "com.ryanmorrisroe.lyriamp.data.receiver.SocketEiscpTransport*"
                    )
                }
            }
            verify {
                rule {
                    minBound(90)
                }
            }
        }
    }
}

dependencies {
    //Base Android
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.material.kolor.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.graphics.path)
    implementation(libs.androidx.paging.compose)
    implementation(libs.androidx.paging.runtime)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.concurrent.futures)
    implementation(libs.androidx.navigation.compose)

    // Networking
    implementation(libs.ktor.client.android)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)

    // Image Loading
    implementation(libs.coil.compose)

    // Media3
    implementation(libs.androidx.media3.session)

    // Testing
    testImplementation(libs.junit)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)

    // Debug
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}