// Stand-in for :core, an Android library like the real one. The plugin only needs the class to exist
// on the app classpath; D8 does not link-check call targets, so the hook methods are not declared.
plugins {
    id("com.android.library")
}

android {
    namespace = "com.fixture.hooks"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    defaultConfig {
        minSdk = 24
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
