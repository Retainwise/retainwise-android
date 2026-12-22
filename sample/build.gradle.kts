// A small app to try the SDK on an emulator against your local server or a test key. Not published.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.retainwise.sample"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.retainwise.sample"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        // ./gradlew :sample:installDebug -PretainwiseKey=pk_test_... -PretainwiseHost=http://10.0.2.2:8080
        val key = (findProperty("retainwiseKey") as String?) ?: "pk_test_replace_me"
        val host = (findProperty("retainwiseHost") as String?) ?: "http://10.0.2.2:8080"
        buildConfigField("String", "RETAINWISE_KEY", "\"$key\"")
        buildConfigField("String", "RETAINWISE_HOST", "\"$host\"")
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(project(":retainwise"))
}
