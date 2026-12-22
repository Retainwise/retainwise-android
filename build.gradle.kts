// Versions known to work together: AGP 8.7 needs Gradle 8.9+ and JDK 17; Kotlin 2.0 needs its Compose plugin.
plugins {
    id("com.android.application") version "8.7.3" apply false
    id("com.android.library") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
}
