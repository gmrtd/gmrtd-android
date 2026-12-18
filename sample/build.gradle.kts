plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "io.github.gmrtd.android.sample"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.gmrtd.android.sample"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":gmrtd"))
    implementation(libs.kotlinx.coroutines.android)
}
