plugins {
    alias(libs.plugins.androidLibrary)
    `maven-publish`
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
    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

// Alpha publication. The version comes from the tag (JitPack exports it as VERSION); see jitpack.yml.
// The artifact stays `core`: JitPack consumers resolve it as <group>:core:<tag>.
publishing {
    publications {
        register<MavenPublication>("release") {
            groupId = providers.gradleProperty("activityTracker.group")
                .orElse(providers.environmentVariable("GROUP"))
                .orElse("com.github.santimattius.android-application-lifecycle").get()
            artifactId = "core"
            version = providers.gradleProperty("activityTracker.version")
                .orElse(providers.environmentVariable("VERSION"))
                .orElse("0.0.0-SNAPSHOT").get()
            afterEvaluate { from(components["release"]) }
            pom {
                name = "Activity Tracker"
                description = "Tracks Activity launches and lifecycle transitions without touching the main thread."
                url = "https://github.com/santimattius/android-application-lifecycle"
            }
        }
    }
}

dependencies {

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
