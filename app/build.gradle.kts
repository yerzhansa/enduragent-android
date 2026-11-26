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
        versionCode = 2
        versionName = "0.1.1"
        buildConfigField("String", "OPENROUTER_API_KEY", "\"\"")
        buildConfigField("long", "PLAY_CLOUD_PROJECT_NUMBER", "0L")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    val local = Properties()
    val localFile = rootProject.file("local.properties")
    if (localFile.exists()) {
        localFile.inputStream().use { local.load(it) }
    }
    val playCloudProjectNumber = (local.getProperty("play.cloud.project.number")
        ?: System.getenv("PLAY_CLOUD_PROJECT_NUMBER")
        ?: "0")
        .filter { it.isDigit() }
        .ifEmpty { "0" }
    signingConfigs {
        create("upload") {
            val store = local.getProperty("upload.store.file")
            if (!store.isNullOrBlank()) {
                storeFile = file(store)
                storePassword = local.getProperty("upload.store.password")
                keyAlias = local.getProperty("upload.key.alias")
                keyPassword = local.getProperty("upload.key.password")
            }
        }
    }
    buildTypes {
        getByName("debug") {
            val key = local.getProperty("openrouter.api.key")
                ?: System.getenv("OPENROUTER_API_KEY")
                ?: ""
            val escaped = key.replace("\\", "\\\\").replace("\"", "\\\"")
            buildConfigField("String", "OPENROUTER_API_KEY", "\"$escaped\"")
            buildConfigField("long", "PLAY_CLOUD_PROJECT_NUMBER", "${playCloudProjectNumber}L")
        }
        getByName("release") {
            signingConfig = signingConfigs.getByName("upload")
            buildConfigField("long", "PLAY_CLOUD_PROJECT_NUMBER", "${playCloudProjectNumber}L")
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
    implementation(libs.okhttp)
    implementation(libs.play.integrity)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.androidx.security.crypto)
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.kotlinx.coroutines.core)
}
