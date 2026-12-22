pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "retainwise-android"

include(":retainwise")          // the SDK: com.retainwise:retainwise-android
include(":retainwise-compose")  // optional Jetpack Compose helper: com.retainwise:retainwise-compose
include(":sample")              // a small app to try it (not published)
