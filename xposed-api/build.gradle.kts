import java.io.File
import java.util.Properties

plugins {
    id("java-library")
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

val androidJar: File = run {
    val localPropsSdk = rootProject.file("local.properties")
        .takeIf { it.isFile }
        ?.let { f -> Properties().apply { f.inputStream().use(::load) }.getProperty("sdk.dir") }

    val sdkCandidates = listOfNotNull(
        System.getenv("ANDROID_HOME")?.takeIf { it.isNotBlank() },
        System.getenv("ANDROID_SDK_ROOT")?.takeIf { it.isNotBlank() },
        localPropsSdk?.takeIf { it.isNotBlank() },
        File(System.getProperty("user.home"), "android-sdk").path,
    ).map(::File).filter { it.isDirectory }

    val resolved = sdkCandidates.firstNotNullOfOrNull { sdkDir ->
        val platformsDir = File(sdkDir, "platforms")
        val preferred = File(platformsDir, "android-36/android.jar")
        if (preferred.isFile) {
            preferred
        } else {
            platformsDir.listFiles()
                ?.filter { it.isDirectory && it.name.startsWith("android-") }
                ?.sortedByDescending { it.name.removePrefix("android-").toIntOrNull() ?: 0 }
                ?.map { File(it, "android.jar") }
                ?.firstOrNull { it.isFile }
        }
    }

    resolved ?: error(
        "Unable to locate android.jar. Checked SDK roots: ${sdkCandidates.joinToString { it.path }}"
    )
}

dependencies {
    compileOnly(files(androidJar))
}
