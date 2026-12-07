plugins {
    id("com.android.application") version "9.5.3"
    id("io.github.santimattius.activity-tracker") version "v0.1.0-alpha02"
}
android {
    namespace = "io.github.santimattius.jitpackconsumer"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    defaultConfig {
        applicationId = "io.github.santimattius.jitpackconsumer"
        minSdk = 24
        targetSdk = 37
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation("com.github.santimattius.android-application-lifecycle:core:v0.1.0-alpha02")
}
