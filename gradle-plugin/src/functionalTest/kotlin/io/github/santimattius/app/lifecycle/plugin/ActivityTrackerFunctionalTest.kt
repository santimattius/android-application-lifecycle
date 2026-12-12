package io.github.santimattius.app.lifecycle.plugin

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.TaskOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.ClassRule
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters
import org.junit.rules.TemporaryFolder

/**
 * End to end tests against a real AGP 9 build. Every TestKit run is expensive, so the tests share
 * one project directory, run in name order and combine several assertions per build. Each test
 * states which earlier state it relies on.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ActivityTrackerFunctionalTest {

    companion object {
        @ClassRule
        @JvmField
        val tmp = TemporaryFolder()

        private val project: FixtureProject by lazy { FixtureProject(tmp.newFolder("fixture")) }

        private const val DEBUG_TASK = ":app:transformDebugClassesWithAsm"
        private const val RELEASE_TASK = ":app:transformReleaseClassesWithAsm"
    }

    private fun transformed(variant: String, simpleName: String, pkg: String) =
        project.dir.resolve("app/build/intermediates/classes/$variant/transform${variant.replaceFirstChar { it.uppercase() }}ClassesWithAsm/dirs/${pkg.replace('.', '/')}/$simpleName.class")

    private fun BuildResult.outcome(path: String) = task(path)?.outcome

    private fun assertRewritten(classFile: java.io.File) {
        assertTrue("$classFile must exist", classFile.isFile)
        val calls = callsIn(classFile)
        assertTrue("hook call missing in $calls", calls.any { it.isHookCall() })
        assertFalse("original startActivity still present in $calls", calls.any { it.isOriginalStartActivity() })
    }

    private fun assertNotRewritten(classFile: java.io.File) {
        assertTrue("$classFile must exist", classFile.isFile)
        val calls = callsIn(classFile)
        assertFalse("unexpected hook call in $calls", calls.any { it.isHookCall() })
        assertTrue("original startActivity missing in $calls", calls.any { it.isOriginalStartActivity() })
    }

    /** (a) debug is rewritten; (b) release is untouched with the defaults. Scope ALL is the default. */
    @Test
    fun t1_debugIsRewrittenAndReleaseIsNotByDefault() {
        val result = project.build("assembleDebug", "assembleRelease")

        assertEquals(TaskOutcome.SUCCESS, result.outcome(":app:checkDebugActivityTrackerHooks"))
        assertEquals(TaskOutcome.SUCCESS, result.outcome(DEBUG_TASK))
        assertRewritten(transformed("debug", "Launcher", "com.fixture.app"))
        assertRewritten(transformed("debug", "ExcludedLauncher", "com.fixture.excluded"))

        assertNull("release must not be transformed by default", result.outcome(RELEASE_TASK))
        assertNull(result.outcome(":app:checkReleaseActivityTrackerHooks"))
        assertFalse(project.dir.resolve("app/build/intermediates/classes/release").exists())
        assertNotRewritten(project.dir.resolve("app/build/intermediates/javac/release/compileReleaseJavaWithJavac/classes/com/fixture/app/Launcher.class"))
    }

    /** (b) includeReleaseVariants and (c) excludes, with scope PROJECT. Relies on t1 having built debug. */
    @Test
    fun t2_includeReleaseVariantsAndExcludesDsl() {
        val result = project.build(
            "assembleRelease",
            "-Pfx.includeRelease=true",
            "-Pfx.excludes=com.fixture.excluded",
            "-Pfx.instrumentDependencies=false",
        )

        assertEquals(TaskOutcome.SUCCESS, result.outcome(RELEASE_TASK))
        assertRewritten(transformed("release", "Launcher", "com.fixture.app"))
        assertNotRewritten(transformed("release", "ExcludedLauncher", "com.fixture.excluded"))
    }

    /** (e) the second run reuses the configuration cache entry and the instrumented output is up to date. */
    @Test
    fun t3_configurationCache() {
        val first = project.build("assembleDebug", "--configuration-cache")
        assertTrue(first.output, "Configuration cache entry stored" in first.output)

        val second = project.build("assembleDebug", "--configuration-cache")
        assertTrue(second.output, "Reusing configuration cache" in second.output)
        assertTrue(second.output, "Configuration cache entry reused" in second.output)
        assertTrue(second.outcome(DEBUG_TASK) in setOf(TaskOutcome.UP_TO_DATE, TaskOutcome.FROM_CACHE))
        assertTrue(second.outcome(":app:checkDebugActivityTrackerHooks") in setOf(TaskOutcome.UP_TO_DATE, TaskOutcome.FROM_CACHE))
        assertRewritten(transformed("debug", "Launcher", "com.fixture.app"))
    }

    /**
     * (d) a classpath without the hooks fails early with an actionable message and never transforms,
     * also under the configuration cache (the task must not touch `Project` at execution time).
     */
    @Test
    fun t4_missingHooksFailsFast() {
        val result = project.buildAndFail("assembleDebug", "-Pfx.noHooks=true", "--configuration-cache")

        assertEquals(TaskOutcome.FAILED, result.outcome(":app:checkDebugActivityTrackerHooks"))
        assertTrue(result.output, "Add the :core dependency" in result.output)
        assertTrue(result.output, "io.github.santimattius.app.lifecycle.core.LaunchHooks" in result.output)
        assertTrue(result.output, "Calculating task graph" in result.output)
        assertFalse(result.output, "Task.project" in result.output)
        assertFalse(result.output, Regex("\\d+ problems? w(as|ere) found").containsMatchIn(result.output))
        assertNull("the transform must not run", result.outcome(DEBUG_TASK))
    }

    private fun hookCalls(simpleName: String, vararg hookOwnerAndName: Pair<String, String>) {
        val file = transformed("debug", simpleName, "com.fixture.app")
        assertTrue("$file must exist", file.isFile)
        val calls = callsIn(file)
        val prefix = "io/github/santimattius/app/lifecycle/core/"
        for ((owner, name) in hookOwnerAndName) {
            assertTrue(
                "$prefix$owner.$name missing in $calls",
                calls.any { it.opcode == org.objectweb.asm.Opcodes.INVOKESTATIC && it.owner == prefix + owner && it.name == name },
            )
            assertFalse(
                "original $name still present in $calls",
                calls.any { it.opcode == org.objectweb.asm.Opcodes.INVOKEVIRTUAL && it.name == name },
            )
        }
    }

    /** The deprecated Activity methods and framework Fragment calls are rewritten in a real build. Relies on t1. */
    @Test
    fun t5_legacyActivityAndFrameworkFragmentCallsAreRewritten() {
        val result = project.build("assembleDebug")
        assertTrue(result.output, result.outcome(DEBUG_TASK) in setOf(TaskOutcome.SUCCESS, TaskOutcome.UP_TO_DATE, TaskOutcome.FROM_CACHE))

        hookCalls(
            "LegacyLaunchers\$Host",
            "LaunchHooks" to "startActivityFromChild",
            "LaunchHooks" to "startIntentSenderFromChild",
            "LaunchHooks" to "startActivityFromFragment",
        )
        hookCalls(
            "LegacyLaunchers\$LegacyFragment",
            "FrameworkFragmentLaunchHooks" to "startActivity",
            "FrameworkFragmentLaunchHooks" to "startActivityForResult",
            "FrameworkFragmentLaunchHooks" to "startIntentSenderForResult",
        )
    }

    /** `PendingIntent.send` call sites are rewritten in a real build. Relies on t1. */
    @Test
    fun t6_pendingIntentSendCallsAreRewritten() {
        val result = project.build("assembleDebug")
        assertTrue(result.output, result.outcome(DEBUG_TASK) in setOf(TaskOutcome.SUCCESS, TaskOutcome.UP_TO_DATE, TaskOutcome.FROM_CACHE))

        hookCalls("PendingIntentLaunchers", "PendingIntentLaunchHooks" to "send")
        val sends = callsIn(transformed("debug", "PendingIntentLaunchers", "com.fixture.app"))
            .count { it.opcode == org.objectweb.asm.Opcodes.INVOKESTATIC && it.owner.endsWith("/PendingIntentLaunchHooks") && it.name == "send" }
        assertEquals(3, sends)
    }

    /**
     * Version skew: a `core` that lacks one hook method fails the build before the transform, naming the
     * method and the fix. Runs last (name order) and restores the stub, so it leaves the shared project intact.
     */
    @Test
    fun t7_missingHookMethodFailsFast() {
        val stub = project.dir.resolve("hooks/src/main/java/io/github/santimattius/app/lifecycle/core/PendingIntentLaunchHooks.java")
        val original = stub.readText()
        val dropped = original.lines().filter { "send(android.app.PendingIntent p0, java.lang.String p1, java.lang.String p2)" in it }
        assertEquals(1, dropped.size)
        try {
            stub.writeText(original.lines().filterNot { it in dropped }.joinToString("\n"))
            val result = project.buildAndFail("assembleDebug", "--configuration-cache")

            assertEquals(TaskOutcome.FAILED, result.outcome(":app:checkDebugActivityTrackerHooks"))
            assertTrue(result.output, "PendingIntentLaunchHooks.send (Landroid/app/PendingIntent;Ljava/lang/String;Ljava/lang/String;)V" in result.output)
            assertTrue(result.output, "plugin and :core versions must match" in result.output)
            assertTrue(result.output, "same version (tag)" in result.output)
            assertFalse(result.output, "Task.project" in result.output)
            assertNull("the transform must not run", result.outcome(DEBUG_TASK))
        } finally {
            stub.writeText(original)
        }
    }
}
