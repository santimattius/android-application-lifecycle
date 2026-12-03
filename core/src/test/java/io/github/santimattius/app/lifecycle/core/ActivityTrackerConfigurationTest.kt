package io.github.santimattius.app.lifecycle.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

class ActivityTrackerConfigurationTest {

    @Test
    fun `default configuration has tracing enabled and no listeners`() {
        val configuration = ActivityTrackerConfiguration.Builder().build()

        assertTrue(configuration.isTracingEnabled)
        assertTrue(configuration.eventListeners.isEmpty())
    }

    @Test
    fun `builder keeps listeners in registration order`() {
        val first = LifecycleEventListener { }
        val second = LifecycleEventListener { }

        val configuration = ActivityTrackerConfiguration.Builder()
            .addEventListener(first)
            .addEventListener(second)
            .build()

        assertEquals(listOf(first, second), configuration.eventListeners)
    }

    @Test
    fun `builder applies tracing flag and executor`() {
        val executor = Executor { it.run() }

        val configuration = ActivityTrackerConfiguration.Builder()
            .setTracingEnabled(false)
            .setEventExecutor(executor)
            .build()

        assertFalse(configuration.isTracingEnabled)
        assertSame(executor, configuration.eventExecutor)
    }

    @Test
    fun `builder keeps the trampoline predicate`() {
        val predicate: (android.app.Activity) -> Boolean = { true }

        val configuration = ActivityTrackerConfiguration.Builder()
            .setTrampolinePredicate(predicate)
            .build()

        assertSame(predicate, configuration.trampolinePredicate)
    }

    @Test
    fun `built configuration is not affected by later builder changes`() {
        val builder = ActivityTrackerConfiguration.Builder()
        val configuration = builder.build()

        builder.addEventListener { }

        assertTrue(configuration.eventListeners.isEmpty())
    }

    @Test
    fun `default executor runs tasks on a single background thread`() {
        val executor = ActivityTrackerConfiguration.Builder().build().eventExecutor
        val threads = mutableListOf<Thread>()
        val latch = CountDownLatch(2)

        repeat(2) {
            executor.execute {
                synchronized(threads) { threads.add(Thread.currentThread()) }
                latch.countDown()
            }
        }

        assertTrue(latch.await(5, TimeUnit.SECONDS))
        assertSame(threads[0], threads[1])
        assertNotEquals(Thread.currentThread(), threads[0])
        assertTrue(threads[0].isDaemon)
    }

    @Test
    fun `provider exposes a configuration`() {
        val expected = ActivityTrackerConfiguration.Builder().build()
        val provider = object : ActivityTrackerConfiguration.Provider {
            override val activityTrackerConfiguration = expected
        }

        assertSame(expected, provider.activityTrackerConfiguration)
    }
}
