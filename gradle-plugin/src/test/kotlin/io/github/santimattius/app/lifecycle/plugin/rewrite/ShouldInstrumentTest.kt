package io.github.santimattius.app.lifecycle.plugin.rewrite

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShouldInstrumentTest {

    @Test
    fun excludesTheCoreRuntimeAndThePluginItself() {
        assertFalse(shouldInstrument("io.github.santimattius.app.lifecycle.core.LaunchHooks"))
        assertFalse(shouldInstrument("io/github/santimattius/app/lifecycle/core/launch/LaunchRuntime"))
        assertFalse(shouldInstrument("io.github.santimattius.app.lifecycle.plugin.rewrite.LaunchRewriter"))
    }

    @Test
    fun instrumentsApplicationClasses() {
        assertTrue(shouldInstrument("com.example.MainActivity"))
        assertTrue(shouldInstrument("io.github.santimattius.app.lifecycle.coreish.Other"))
    }

    @Test
    fun honoursExtraExcludedPrefixesInEitherSeparatorStyle() {
        assertFalse(shouldInstrument("com.example.generated.Foo", listOf("com/example/generated/")))
        assertFalse(shouldInstrument("com/example/generated/Foo", listOf("com.example.generated.")))
        assertTrue(shouldInstrument("com.example.Foo", listOf("com.example.generated.")))
    }
}

class ShouldInstrumentPrefixTest {

    @Test
    fun extraPrefixesMatchOnPackageBoundariesOnly() {
        assertFalse(shouldInstrument("com.foo.Bar", listOf("com.foo")))
        assertFalse(shouldInstrument("com/foo/sub/Bar", listOf("com/foo")))
        assertTrue(shouldInstrument("com.foobar.Bar", listOf("com.foo")))
        assertTrue(shouldInstrument("com/foobar/Bar", listOf("com/foo/")))
    }

    @Test
    fun blankOrEmptyPrefixesAreRejected() {
        for (bad in listOf("", "   ", ".", "/")) {
            try {
                shouldInstrument("com.example.Foo", listOf(bad))
                org.junit.Assert.fail("expected IllegalArgumentException for '$bad'")
            } catch (expected: IllegalArgumentException) {
            }
        }
    }

    @Test
    fun filterObjectPrecomputesTheSameDecision() {
        val filter = InstrumentationFilter(listOf("com.foo"))
        assertFalse(filter.shouldInstrument("com.foo.Bar"))
        assertTrue(filter.shouldInstrument("com.foobar.Bar"))
        assertFalse(filter.shouldInstrument("io.github.santimattius.app.lifecycle.core.X"))
    }
}
