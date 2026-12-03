package io.github.santimattius.app.lifecycle.plugin

import io.github.santimattius.app.lifecycle.plugin.rewrite.HookTable
import io.github.santimattius.app.lifecycle.plugin.rewrite.InstrumentationFilter
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchTrackingExtensionTest {

    private fun extension() = ProjectBuilder.builder().build().let { project ->
        project.pluginManager.apply("io.github.santimattius.app.lifecycle.launch-tracking")
        project.extensions.getByType(LaunchTrackingExtension::class.java)
    }

    @Test
    fun defaults() {
        val ext = extension()
        assertTrue(ext.enabled.get())
        assertFalse(ext.includeReleaseVariants.get())
        assertTrue(ext.instrumentDependencies.get())
        assertTrue(ext.excludes.get().containsAll(listOf("androidx.compose", "kotlin", "kotlinx", "org.jetbrains")))
    }

    @Test
    fun addingExcludesKeepsTheDefaults() {
        val ext = extension()
        ext.excludes.add("com.example.generated")
        assertTrue("com.example.generated" in ext.excludes.get())
        assertTrue("kotlinx" in ext.excludes.get())
    }

    @Test
    fun setReplacesTheDefaults() {
        val ext = extension()
        ext.excludes.set(listOf("only.this"))
        assertEquals(setOf("only.this"), ext.excludes.get())
    }

    @Test
    fun applyingWithoutAndroidIsANoOpThatStillRegistersTheExtension() {
        val project = ProjectBuilder.builder().build()
        project.pluginManager.apply("io.github.santimattius.app.lifecycle.launch-tracking")
        assertNotNull(project.extensions.findByName("launchTracking"))
    }

    @Test
    fun variantSelection() {
        assertTrue(shouldInstrumentVariant(enabled = true, includeReleaseVariants = false, debuggable = true))
        assertFalse(shouldInstrumentVariant(enabled = true, includeReleaseVariants = false, debuggable = false))
        assertTrue(shouldInstrumentVariant(enabled = true, includeReleaseVariants = true, debuggable = false))
        assertFalse(shouldInstrumentVariant(enabled = false, includeReleaseVariants = true, debuggable = true))
    }

    @Test
    fun defaultExcludesComposeWithTheMandatoryBuiltIns() {
        val filter = InstrumentationFilter(extension().excludes.get())
        assertFalse(filter.shouldInstrument("androidx.compose.ui.Modifier"))
        assertFalse(filter.shouldInstrument("kotlinx.coroutines.Job"))
        assertFalse(filter.shouldInstrument("io.github.santimattius.app.lifecycle.core.LaunchHooks"))
        assertTrue(filter.shouldInstrument("com.example.MainActivity"))
        // "kotlin" is a package prefix, not a string prefix
        assertTrue(filter.shouldInstrument("kotlinish.Thing"))
    }

    @Test
    fun hookTableFingerprintIsStableAndSensitiveToTheRules() {
        val table = HookTable.default()
        assertEquals(table.fingerprint, HookTable.parse(HookTable::class.java.getResource(HookTable.RESOURCE)!!.readText()).fingerprint)
        assertEquals(64, table.fingerprint.length)
        assertNotEquals(table.fingerprint, HookTable(table.rules.drop(1)).fingerprint)
    }

    @Test
    fun blankExcludesFailAtConfigurationTimeWithAClearMessage() {
        validateExcludes(listOf("com.example", "kotlin"))
        for (bad in listOf("", "  ", ".", "/")) {
            try {
                validateExcludes(listOf("com.example", bad))
                org.junit.Assert.fail("expected a GradleException for '$bad'")
            } catch (e: org.gradle.api.GradleException) {
                assertTrue(e.message!!, "launchTracking.excludes" in e.message!!)
            }
        }
    }
}
