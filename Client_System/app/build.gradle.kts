import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

val localProperties = Properties().apply {
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.exists()) {
        localPropertiesFile.bufferedReader(Charsets.UTF_8).use { load(it) }
    }
}

android {
    namespace = "com.example.photoviewer"
    compileSdk {
        version = release(37)
    }

    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        applicationId = "com.example.photoviewer"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        val djangoToken = localProperties.getProperty("DJANGO_TOKEN", "")
            .trim()
            .removeSurrounding("\"")
            .removeSurrounding("'")
        buildConfigField("String", "DJANGO_TOKEN", "\"$djangoToken\"")

        val wsUrl = localProperties.getProperty("WS_URL", "")
            .trim()
            .removeSurrounding("\"")
            .removeSurrounding("'")
        buildConfigField("String", "WS_URL", "\"$wsUrl\"")
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}