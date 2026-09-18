import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "icu.enduragent.android"
    compileSdk {
        version = release(37)
    }
    defaultConfig {
        applicationId = "icu.enduragent.app"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "OPENROUTER_API_KEY", "\"\"")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    buildTypes {
        getByName("debug") {
            val local = Properties()
            val file = rootProject.file("local.properties")
            if (file.exists()) {
                file.inputStream().use { local.load(it) }
            }
            val key = local.getProperty("openrouter.api.key")
                ?: System.getenv("OPENROUTER_API_KEY")
                ?: ""
            val escaped = key.replace("\\", "\\\\").replace("\"", "\\\"")
            buildConfigField("String", "OPENROUTER_API_KEY", "\"$escaped\"")
        }
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":host"))
    implementation(project(":coach"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.kotlinx.coroutines.android)
}
