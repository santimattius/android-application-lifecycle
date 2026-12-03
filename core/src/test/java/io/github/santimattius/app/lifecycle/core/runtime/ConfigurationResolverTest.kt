package io.github.santimattius.app.lifecycle.core.runtime

import io.github.santimattius.app.lifecycle.core.ActivityTrackerConfiguration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigurationResolverTest {

    private val resolved = mutableListOf<ActivityTrackerConfiguration>()
    private val errors = mutableListOf<Throwable>()

    private fun configuration() = ActivityTrackerConfiguration.Builder().build()

    private fun resolver(
        explicit: ActivityTrackerConfiguration? = null,
        application: () -> Any? = { Any() },
    ) = ConfigurationResolver(explicit, application, { resolved.add(it) }, { errors.add(it) })

    private class ProviderApp(val configuration: ActivityTrackerConfiguration) :
        ActivityTrackerConfiguration.Provider {
        override val activityTrackerConfiguration get() = configuration
    }

    @Test
    fun `nothing is resolved until asked`() {
        resolver()

        assertTrue(resolved.isEmpty())
    }

    @Test
    fun `an application that is a provider supplies the configuration`() {
        val fromApp = configuration()

        resolver(application = { ProviderApp(fromApp) }).resolve()

        assertEquals(1, resolved.size)
        assertSame(fromApp, resolved.single())
    }

    @Test
    fun `an explicit configuration wins over the provider and the application is not read`() {
        val explicit = configuration()
        var read = false

        resolver(explicit) { read = true; ProviderApp(configuration()) }.resolve()

        assertSame(explicit, resolved.single())
        assertTrue(!read)
    }

    @Test
    fun `an application that is not a provider gets the defaults`() {
        resolver(application = { Any() }).resolve()

        assertEquals(1, resolved.size)
        assertTrue(resolved.single().eventListeners.isEmpty())
    }

    @Test
    fun `a missing application gets the defaults`() {
        resolver(application = { null }).resolve()

        assertEquals(1, resolved.size)
    }

    @Test
    fun `a failing provider falls back to the defaults and reports the error`() {
        val failure = IllegalStateException("boom")
        val app = object : ActivityTrackerConfiguration.Provider {
            override val activityTrackerConfiguration: ActivityTrackerConfiguration
                get() = throw failure
        }

        resolver(application = { app }).resolve()

        assertEquals(1, resolved.size)
        assertSame(failure, errors.single())
    }

    @Test
    fun `resolution happens at most once`() {
        val resolver = resolver(application = { ProviderApp(configuration()) })

        repeat(3) { resolver.resolve() }

        assertEquals(1, resolved.size)
    }

    @Test
    fun `a failing resolution is not retried`() {
        val resolver = resolver(application = { error("boom") })

        resolver.resolve()
        resolver.resolve()

        assertEquals(1, resolved.size)
        assertEquals(1, errors.size)
    }

    @Test
    fun `concurrent callers resolve once`() {
        val resolver = resolver(application = { ProviderApp(configuration()) })
        val threads = List(8) { Thread { resolver.resolve() } }

        threads.forEach(Thread::start)
        threads.forEach(Thread::join)

        assertEquals(1, resolved.size)
    }

    @Test
    fun `an explicit configuration given before the resolution wins over the provider`() {
        val explicit = configuration()
        val resolver = resolver(application = { ProviderApp(configuration()) })

        assertTrue(resolver.useExplicit(explicit))
        resolver.resolve()

        assertSame(explicit, resolved.single())
    }

    @Test
    fun `a later explicit configuration replaces an earlier one until the resolution`() {
        val first = configuration()
        val second = configuration()
        val resolver = resolver(first)

        assertTrue(resolver.useExplicit(second))
        resolver.resolve()

        assertSame(second, resolved.single())
    }

    @Test
    fun `an explicit configuration given after the resolution is refused`() {
        val resolver = resolver()
        resolver.resolve()

        assertTrue(!resolver.useExplicit(configuration()))
        resolver.resolve()

        assertEquals(1, resolved.size)
    }

    @Test
    fun `a provider that throws an error falls back to the defaults`() {
        val failure = NoSuchMethodError("boom")
        val app = object : ActivityTrackerConfiguration.Provider {
            override val activityTrackerConfiguration: ActivityTrackerConfiguration
                get() = throw failure
        }

        resolver(application = { app }).resolve()

        assertEquals(1, resolved.size)
        assertSame(failure, errors.single())
    }

    @Test
    fun `an application lookup that throws an error falls back to the defaults`() {
        resolver(application = { throw StackOverflowError() }).resolve()

        assertEquals(1, resolved.size)
        assertEquals(1, errors.size)
    }

    @Test
    fun `a failing handover is reported, not propagated, and not repeated`() {
        val failure = IllegalStateException("handover")
        val resolver = ConfigurationResolver(null, { Any() }, { throw failure }, { errors.add(it) })

        resolver.resolve()
        resolver.resolve()

        assertSame(failure, errors.single())
    }

    @Test
    fun `a handover that throws an error is not propagated either`() {
        val failure = LinkageError("handover")
        val resolver = ConfigurationResolver(null, { Any() }, { throw failure }, { errors.add(it) })

        resolver.resolve()

        assertSame(failure, errors.single())
    }
}
