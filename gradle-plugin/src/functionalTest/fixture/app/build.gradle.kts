plugins {
    id("com.android.application")
    id("io.github.santimattius.app.lifecycle.launch-tracking")
}

android {
    namespace = "com.fixture.app"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    defaultConfig {
        applicationId = "com.fixture.app"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

fun flag(name: String) = providers.gradleProperty(name).map(String::toBoolean).orElse(false)

launchTracking {
    includeReleaseVariants.set(flag("fx.includeRelease"))
    providers.gradleProperty("fx.instrumentDependencies").orNull?.let { instrumentDependencies.set(it.toBoolean()) }
    providers.gradleProperty("fx.excludes").orNull?.split(',')?.forEach { excludes.add(it) }
}

dependencies {
    // `-Pfx.noHooks=true` simulates an app that forgot the :core dependency.
    if (!flag("fx.noHooks").get()) {
        implementation(project(":hooks"))
    }
}
