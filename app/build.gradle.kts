plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.jetbrains.kotlin.compose)
}

android {
    namespace = "com.allmybatteries.helper"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.allmybatteries.helper"
        minSdk = 24
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    packaging.resources.excludes += setOf("META-INF/INDEX.LIST", "META-INF/DEPENDENCIES")
}

dependencies {
    implementation(libs.activity)
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation(platform(libs.bom))
    implementation(libs.material)
    implementation(libs.coroutines)
    implementation(libs.cio)
    implementation(libs.jmdns)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
}
