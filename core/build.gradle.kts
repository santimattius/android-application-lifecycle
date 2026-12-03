plugins {
    alias(libs.plugins.androidLibrary)
}

android {
    namespace = "io.github.santimattius.app.lifecycle.core"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        minSdk = 24

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {

    // Exposed in the public API (LifecycleOwner, DefaultLifecycleObserver, ProcessLifecycleOwner).
    api(libs.androidx.lifecycle.process)

    // Only the lightweight API: classic system trace sections (androidx.tracing.Trace). It never
    // installs a tracing backend, so apps do not need tracing-wire.
    implementation(libs.androidx.tracing)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
