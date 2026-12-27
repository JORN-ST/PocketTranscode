plugins {
    id("com.android.application") version "9.2.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.10"
}
android {
    namespace = "dev.jorn.pocket"
    compileSdk = 37
    ndkVersion = "30.0.16248370"
    defaultConfig {
        applicationId = "dev.jorn.pocket"
        minSdk = 29
        targetSdk = 37
        versionCode = 10
        versionName = "0.7.3"
        val client = providers.gradleProperty("googleWebClientId").orElse(providers.environmentVariable("GOOGLE_WEB_CLIENT_ID")).getOrElse("")
        require(client.isEmpty() || client.matches(Regex("[a-zA-Z0-9_-]+[.]apps[.]googleusercontent[.]com")))
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"$client\"")
        ndk { abiFilters += (providers.gradleProperty("pocketAbi").orNull?.let { listOf(it) } ?: listOf("arm64-v8a", "armeabi-v7a", "x86_64")) }
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation("androidx.credentials:credentials:1.6.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.6.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.2.1")
    implementation("com.google.android.gms:play-services-auth:21.6.0")
    testImplementation("junit:junit:4.13.2")
    implementation("com.github.mwiede:jsch:2.28.10")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation(platform("androidx.compose:compose-bom:2026.02.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
}
