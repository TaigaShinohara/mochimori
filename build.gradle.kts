// Kotlin 2.4 metadata requires R8 9.1.29 or newer, ahead of AGP 8.7's bundled R8.
buildscript {
    repositories {
        if (System.getenv("MOCHIMORI_LOCAL_MIRROR") == "1") {
            maven { url = uri("http://127.0.0.1:18080/google"); isAllowInsecureProtocol = true }
        } else {
            google()
        }
    }
    dependencies {
        classpath("com.android.tools:r8:9.1.57")
    }
}

plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.4.0" apply false
}
