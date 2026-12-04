import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val signingProps = Properties()
val signingFile = rootProject.file("keystore.properties")
if (signingFile.exists()) signingFile.inputStream().use { signingProps.load(it) }

val githubOwner = (project.findProperty("REVO_GITHUB_OWNER") as String?) ?: "OWNER"
val githubRepo = (project.findProperty("REVO_GITHUB_REPO") as String?) ?: "REVO-Download-Phone"

android {
    namespace = "com.rafathamed.revo"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.rafathamed.revo"
        minSdk = 23
        targetSdk = 35
        versionCode = (System.getenv("REVO_VERSION_CODE") ?: "4").toInt()
        versionName = System.getenv("REVO_VERSION_NAME") ?: "1.3.0"
        buildConfigField("String", "GITHUB_OWNER", "\"$githubOwner\"")
        buildConfigField("String", "GITHUB_REPO", "\"$githubRepo\"")
        buildConfigField("String", "APP_OWNER", "\"RAFAT HAMED\"")
    }

    buildFeatures { buildConfig = true }

    signingConfigs {
        create("release") {
            val storePath = signingProps.getProperty("storeFile")
            if (!storePath.isNullOrBlank()) {
                storeFile = rootProject.file(storePath)
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            val hasReleaseKey = !signingProps.getProperty("storeFile").isNullOrBlank()
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
