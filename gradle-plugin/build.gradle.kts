// Plain `kotlin("jvm")` + `java-gradle-plugin` instead of `kotlin-dsl`: kotlin-dsl pins its own
// embedded Kotlin version, while this build must follow the catalog's Kotlin like every other module.
plugins {
    alias(libs.plugins.kotlinJvm)
    `java-gradle-plugin`
}

kotlin {
    jvmToolchain(17)
}

apply(from = "publishing.gradle.kts")

gradlePlugin {
    plugins {
        create("activityTracker") {
            id = "io.github.santimattius.activity-tracker"
            implementationClass = "io.github.santimattius.app.lifecycle.plugin.ActivityTrackerPlugin"
            displayName = "Activity Tracker"
            description = "Rewrites startActivity-style call sites so Activity Tracker can report launches."
        }
    }
}

// TestKit functional tests live in their own source set so the fast `test` task stays fast.
val functionalTest: SourceSet = sourceSets.create("functionalTest")
gradlePlugin.testSourceSets(functionalTest)

// The plugin compiles against the AGP API only; AGP itself is supplied by the consuming build. The
// functional tests need it on the injected plugin classpath, in the same class loader as the plugin.
val agpForTestKit: Configuration = configurations.create("agpForTestKit") {
    isCanBeConsumed = false
    isCanBeResolved = true
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
        attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
    }
}

dependencies {
    // AGP 9.5.3 pins ASM 9.9. At runtime the plugin gets ASM from the AGP/Gradle classpath, so the
    // engine only needs it to compile; tests need it on their own runtime classpath.
    compileOnly(libs.asm)
    compileOnly(libs.agp.gradle.api)

    testImplementation(libs.asm)
    testImplementation(libs.asm.util)
    testImplementation(libs.asm.commons)
    testImplementation(libs.agp.gradle.api)
    testImplementation(gradleApi())
    testImplementation(libs.junit)

    agpForTestKit(libs.agp.gradle)
    "functionalTestImplementation"(libs.junit)
    "functionalTestImplementation"(libs.asm)
}

tasks.pluginUnderTestMetadata {
    pluginClasspath.from(agpForTestKit)
}

tasks.test {
    // Rewritten fixtures are loaded by a custom class loader ("remote" classes); force the verifier
    // on for every class regardless of the JDK default.
    jvmArgs("-Xverify:all")
}

val functionalTestTask = tasks.register<Test>("functionalTest") {
    description = "Runs the TestKit functional tests against a fixture Android project."
    group = "verification"
    testClassesDirs = functionalTest.output.classesDirs
    classpath = functionalTest.runtimeClasspath
    // Real Android builds are slow and the plugin under test is rebuilt by dependsOn, not by `test`.
    shouldRunAfter(tasks.test)
    // The fixture reads the SDK location from the environment or the repo's local.properties.
    systemProperty("repo.root", projectDir.parentFile.absolutePath)
    val fixture = layout.projectDirectory.dir("src/functionalTest/fixture")
    inputs.dir(fixture).withPropertyName("fixture").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("fixture.dir", fixture.asFile.absolutePath)
    // The fixture build compiles against the SDK, so a different SDK location must not reuse a result.
    inputs.property("androidHome", providers.environmentVariable("ANDROID_HOME").orElse(""))
    inputs.property("androidSdkRoot", providers.environmentVariable("ANDROID_SDK_ROOT").orElse(""))
    inputs.files(layout.projectDirectory.file("../local.properties")).withPropertyName("localProperties")
        .withPathSensitivity(PathSensitivity.NONE).optional()
    maxParallelForks = 1
}

tasks.check {
    dependsOn(functionalTestTask)
}
