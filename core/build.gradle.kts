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

    // Runs the tracker automatically at process start, before Application.onCreate.
    implementation(libs.androidx.startup.runtime)

    // Only the lightweight API: classic system trace sections (androidx.tracing.Trace). It never
    // installs a tracing backend, so apps do not need tracing-wire.
    implementation(libs.androidx.tracing)

    // ComponentActivity is only touched when the host app has it (see NewIntentSupport).
    compileOnly(libs.androidx.activity)

    // Fragment is only touched by FragmentLaunchHooks, which the rewriter references only from apps
    // that have fragments, so apps without it never load it.
    compileOnly(libs.androidx.fragment)

    testImplementation(libs.junit)
    // Only so the contract test can reflect over FragmentLaunchHooks.
    testImplementation(libs.androidx.fragment)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.activity)
    androidTestImplementation(libs.androidx.fragment)
}
