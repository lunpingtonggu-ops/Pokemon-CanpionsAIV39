plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "jp.championsai.v6"
    compileSdk = 35
    defaultConfig {
        applicationId = "jp.championsai.v6"
        minSdk = 26
        targetSdk = 35
        versionCode = 39
        versionName = "39.0"
    }
}
dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("com.google.mlkit:text-recognition-japanese:16.0.1")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
}
