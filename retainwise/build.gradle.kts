plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("maven-publish")
    id("signing")
}

group = "com.retainwise"
version = "0.1.0"

android {
    namespace = "com.retainwise"
    compileSdk = 35

    defaultConfig {
        minSdk = 24
        consumerProguardFiles("consumer-rules.pro")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        // The core is plain Kotlin; tests never touch android.* (and would fail loudly if they did).
        unitTests.isReturnDefaultValues = false
    }

    publishing {
        singleVariant("release") {
            withSourcesJar()
            withJavadocJar()
        }
    }
}

dependencies {
    // No runtime dependencies beyond the Kotlin standard library (added by the Kotlin plugin).
    testImplementation("junit:junit:4.13.2")
    // Android's org.json is a stub in local unit tests; the real one stands in for it there.
    testImplementation("org.json:json:20240303")
}

// The "release" component exists only after Android configures the variants, hence afterEvaluate (as the AGP
// publishing guide does).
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
                artifactId = "retainwise-android"
                version = project.version.toString()
                pom {
                    name.set("retainwise for Android")
                    description.set("In-app NPS and feedback surveys for Android apps: hear why customers stay or leave, and act on it.")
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
                        // Point at the public repository before the first release (see PUBLISHING.md).
                        url.set("https://github.com/retainwise/retainwise-android")
                        connection.set("scm:git:https://github.com/retainwise/retainwise-android.git")
                    }
                }
            }
        }
        repositories {
            // A local folder; PUBLISHING.md zips it and uploads it to the Central Portal.
            maven {
                name = "staging"
                url = uri(layout.buildDirectory.dir("staging-deploy"))
            }
        }
    }

    signing {
        // Signs only when a key is given (Maven Central needs signatures; local builds don't):
        //   ORG_GRADLE_PROJECT_signingKey / ORG_GRADLE_PROJECT_signingPassword, or -PsigningKey=... -PsigningPassword=...
        val signingKey = findProperty("signingKey") as String?
        val signingPassword = findProperty("signingPassword") as String?
        isRequired = signingKey != null
        if (signingKey != null) {
            useInMemoryPgpKeys(signingKey, signingPassword)
            sign(publishing.publications)
        }
    }
}
