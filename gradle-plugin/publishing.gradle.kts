// Alpha publication of the plugin implementation. Applied from build.gradle.kts.
// The artifact is `activity-tracker-gradle-plugin`; the plugin id is resolved by consumers through
// pluginManagement.resolutionStrategy.useModule (see README), because JitPack does not publish
// plugin markers under arbitrary namespaces. Group and version match :core.
apply(plugin = "maven-publish")

val activityTrackerGroup = providers.gradleProperty("activityTracker.group")
    .orElse(providers.environmentVariable("GROUP"))
    .orElse("com.github.santimattius.android-application-lifecycle").get()
val activityTrackerVersion = providers.gradleProperty("activityTracker.version")
    .orElse(providers.environmentVariable("VERSION"))
    .orElse("0.0.0-SNAPSHOT").get()

group = activityTrackerGroup
version = activityTrackerVersion

extensions.configure<JavaPluginExtension> { withSourcesJar() }

extensions.configure<PublishingExtension> {
    publications.withType<MavenPublication>().configureEach {
        if (name == "pluginMaven") artifactId = "activity-tracker-gradle-plugin"
    }
}
