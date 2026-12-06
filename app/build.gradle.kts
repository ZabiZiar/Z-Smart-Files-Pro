plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.ziar.zsmart"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    defaultConfig {
        applicationId = "dev.ziar.zsmart"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "0.2.1"
        manifestPlaceholders["appLabel"] = "Z Smart Files Pro"
    }
    if (providers.gradleProperty("zsmartPreviewInstall").orNull == "true") {
        buildTypes.getByName("debug").apply {
            applicationIdSuffix = ".preview21"
            manifestPlaceholders["appLabel"] = "Z Smart Files Pro 0.2.1 Preview"
        }
    }
    val signingFile = providers.environmentVariable("ZSMART_KEYSTORE").orNull
    if (signingFile != null) {
        signingConfigs.create("production") {
            storeFile = file(signingFile)
            storePassword = providers.environmentVariable("ZSMART_STORE_PASSWORD").get()
            keyAlias = providers.environmentVariable("ZSMART_KEY_ALIAS").get()
            keyPassword = providers.environmentVariable("ZSMART_KEY_PASSWORD").get()
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("production")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.foundation:foundation")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
}
