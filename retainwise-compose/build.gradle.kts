// Optional: a Jetpack Compose helper. Apps without Compose use only :retainwise.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("maven-publish")
    id("signing")
}

group = "com.retainwise"
version = "0.1.0"

android {
    namespace = "com.retainwise.compose"
    compileSdk = 35

    defaultConfig {
        minSdk = 24
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    publishing {
        singleVariant("release") {
            withSourcesJar()
            withJavadocJar()
        }
    }
}

dependencies {
    api(project(":retainwise"))
    // Only the Compose runtime (for DisposableEffect); the app brings its own Compose UI.
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.runtime:runtime")
}

// Published next to :retainwise as com.retainwise:retainwise-compose (same steps, see PUBLISHING.md).
// On JitPack (it sets JITPACK, GROUP and ARTIFACT) the artifacts are com.github.<owner>.<repo>:<artifactId>:<tag>;
// for Maven Central they are com.retainwise:<artifactId>:<version>.
val publishGroup: String = if (System.getenv("JITPACK") == "true")
    "${System.getenv("GROUP") ?: "com.github.retainwise"}.${System.getenv("ARTIFACT") ?: "retainwise-android"}"
else "com.retainwise"

afterEvaluate {
    publishing {
        publications {
            create<MavenPublication>("release") {
                from(components["release"])
                groupId = publishGroup
                artifactId = "retainwise-compose"
                version = project.version.toString()
                pom {
                    name.set("retainwise for Jetpack Compose")
                    description.set("Optional Jetpack Compose helper for retainwise: report the current screen with RetainwiseScreen(\"Settings\").")
                    url.set("https://retainwise.io")
                    licenses {
                        license {
                            name.set("MIT License")
                            url.set("https://opensource.org/licenses/MIT")
                        }
                    }
                    developers {
                        developer {
                            id.set("retainwise")
                            name.set("retainwise")
                            email.set("hello@retainwise.io")
                        }
                    }
                    scm {
                        url.set("https://github.com/retainwise/retainwise-android")
                        connection.set("scm:git:https://github.com/retainwise/retainwise-android.git")
                    }
                }
            }
        }
        repositories {
            maven {
                name = "staging"
                url = uri(layout.buildDirectory.dir("staging-deploy"))
            }
        }
    }

    signing {
        val signingKey = findProperty("signingKey") as String?
        val signingPassword = findProperty("signingPassword") as String?
        isRequired = signingKey != null
        if (signingKey != null) {
            useInMemoryPgpKeys(signingKey, signingPassword)
            sign(publishing.publications)
        }
    }
}
