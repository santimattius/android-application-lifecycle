// Fixture build for the plugin's TestKit tests. The plugin and AGP come from the injected classpath.
pluginManagement {
    repositories {
        google()
        mavenCentral()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "activity-tracker-fixture"
include(":app")
include(":hooks")
