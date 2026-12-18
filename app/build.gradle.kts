import java.io.File
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val signingPropsFile = run {
    val envPath = System.getenv("HYPEREDGE_SIGNING_FILE")
    if (!envPath.isNullOrBlank()) {
        File(envPath)
    } else {
        File(System.getProperty("user.home"), ".signing/hyperedge-signing.properties")
    }
}

val ciKeystorePath = System.getenv("RELEASE_KEYSTORE_PATH")
val ciKeystorePass = System.getenv("RELEASE_KEYSTORE_PASSWORD")
val ciKeyAlias = System.getenv("RELEASE_KEY_ALIAS")
val ciKeyPass = System.getenv("RELEASE_KEY_PASSWORD")

// The version name deliberately starts with the upstream release this fork is based on, so any
// "is there a newer upstream?" check can compare plain version numbers instead of commit SHAs.
val upstreamBase = providers.gradleProperty("upstreamBase").orElse("1.4.0").get()
val forkBuild = providers.gradleProperty("forkBuild").orElse("221").get()
val appVersionName = providers.gradleProperty("versionName").orElse("$upstreamBase-fork.$forkBuild").get()
val appVersionCode = providers.gradleProperty("versionCode").orNull?.toIntOrNull() ?: 10400221

android {
    namespace = "com.ziadzero.hyperedge"
    compileSdk = 37

    lint {
        // Release builds do not run lintVital: its analyzer pulls org.apache.groovy from Maven
        // Central, which intermittently answers 429 and then blocks the whole signed build.
        checkReleaseBuilds = false
        abortOnError = false
    }

    defaultConfig {
        applicationId = "io.github.ziadzero0.hyperedge"
        minSdk = 35
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName

        buildConfigField("String", "REPO_URL", "\"https://github.com/AbelDuan/HyperEdge\"")
        buildConfigField("String", "UPSTREAM_REPO", "\"Ziadzero0/HyperEdge\"")
        buildConfigField("String", "UPSTREAM_BASE", "\"$upstreamBase\"")
        buildConfigField("String", "FORK_BUILD", "\"$forkBuild\"")
        buildConfigField("String", "DEVELOPER_NAME", "\"ziadzero\"")

        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    signingConfigs {
        if (!ciKeystorePath.isNullOrBlank() && !ciKeystorePass.isNullOrBlank() && !ciKeyAlias.isNullOrBlank() && !ciKeyPass.isNullOrBlank()) {
            create("release") {
                storeFile = file(ciKeystorePath)
                storePassword = ciKeystorePass
                keyAlias = ciKeyAlias
                keyPassword = ciKeyPass
            }
        } else if (signingPropsFile.isFile) {
            create("release") {
                val props = Properties().apply {
                    signingPropsFile.inputStream().use(::load)
                }
                storeFile = file(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("io.github.libxposed:service:102.0.0")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.12.4")

    val composeBom = platform("androidx.compose:compose-bom:2026.01.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}

// libxposed 102.0.0 AARs declare minCompileSdk=37 even though they target minSdk=26
// and use no Android 37 compile-time APIs. Skip the metadata check so builds stay on SDK 36.
tasks.matching { it.name == "checkDebugAarMetadata" || it.name == "checkReleaseAarMetadata" }
    .configureEach {
        enabled = false
    }
