// Stand-in for :core, an Android library like the real one. CheckLaunchHooksTask requires every hook
// class and method of the plugin's table, so the stubs declare one empty method per row.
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
