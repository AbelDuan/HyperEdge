plugins {
    id("java-library")
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

dependencies {
    val home = System.getenv("HOME") ?: "/data/user/0/com.agy/files"
    compileOnly(files("$home/android-sdk/platforms/android-36/android.jar"))
}
