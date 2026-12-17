import java.util.Properties
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    buildFeatures {
        buildConfig = true
    }

    namespace = "com.venice.examhelper"
    compileSdk = 34

    defaultConfig {
        val props = Properties()
        val propsFile = rootProject.file("local.properties")
        if (propsFile.exists()) {
            propsFile.inputStream().use { props.load(it) }
        }
        val apiKey = props.getProperty("GEMINI_API_KEY", "")
            .ifEmpty { System.getenv("GEMINI_API_KEY") ?: "" }
        buildConfigField("String", "GEMINI_API_KEY", "\"$apiKey\"")

        val groqApiKey = props.getProperty("GROQ_API_KEY", "")
            .ifEmpty { System.getenv("GROQ_API_KEY") ?: "" }
        buildConfigField("String", "GROQ_API_KEY", "\"$groqApiKey\"")

        applicationId = "com.venice.examhelper"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
}