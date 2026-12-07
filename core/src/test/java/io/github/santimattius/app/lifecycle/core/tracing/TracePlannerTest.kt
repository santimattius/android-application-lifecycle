package io.github.santimattius.app.lifecycle.core.tracing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TracePlannerTest {

    private val sink = FakeTraceSink()
    private var now = 0L
    private val planner = TracePlanner(sink) { now }

    private val a = 1L
    private val b = 2L
    private val c = 3L
    private val aName = "app.ui.HomeActivity"
    private val bName = "app.ui.DetailActivity"
    private val cName = "app.ui.TrampolineActivity"

    private fun create(id: Long, name: String, recreated: Boolean = false, trampoline: Boolean = false) =
        planner.onCreating(id, name, recreated, trampoline)

    private fun show(id: Long, name: String) {
        create(id, name)
        planner.onStarted(id)
        planner.onResumed(id)
    }

    private fun assertQuiet() {
        assertTrue("expected no trace calls, got ${sink.log}", sink.untouched)
    }

    // region Disabled

    @Test
    fun `a disabled sink is never written to and no activity is tracked`() {
        sink.enabled = false
        assertFalse(planner.onProcessInstalled())
        planner.callbackBegin(TraceCallback.CREATE, aName)
        show(a, aName)
        planner.callbackEnd(TraceCallback.CREATE)
        planner.onPaused(a, false)
        planner.onFirstFrame(a)
        planner.onStopped(a, false)
        planner.onDestroyed(a, false)
        assertQuiet()
    }

    @Test
    fun `a configuration with tracing off writes nothing even when the sink is enabled`() {
        planner.onConfigurationResolved(false)
        assertFalse(planner.onProcessInstalled())
        planner.callbackBegin(TraceCallback.CREATE, aName)
        show(a, aName)
        planner.callbackEnd(TraceCallback.CREATE)
        planner.onFirstFrame(a)
        assertQuiet()
    }

    @Test
    fun `before the configuration is resolved the default of tracing on applies`() {
        assertTrue(planner.onProcessInstalled())
        assertEquals(listOf("S ActivityTracker.appStart"), sink.log)
    }

    @Test
    fun `turning tracing off after the app start began closes it`() {
        planner.onProcessInstalled()
        planner.onConfigurationResolved(false)
        assertEquals(emptyList<String>(), sink.openAsyncNames)
        assertEquals(0, sink.syncDepth)
    }

    @Test
    fun `turning tracing off closes everything that is open`() {
        planner.onProcessInstalled()
        show(a, aName)
        planner.onFirstFrame(a)
        planner.onPaused(a, false)
        create(b, bName)
        planner.onConfigurationResolved(false)
        assertEquals(emptyList<String>(), sink.openAsyncNames)
        // And nothing new starts afterwards.
        val before = sink.log.size
        show(c, cName)
        assertEquals(before, sink.log.size)
    }

    // endregion

    // region App start

    @Test
    fun `app start ends at the first frame of the first activity`() {
        planner.onProcessInstalled()
        show(a, aName)
        planner.onFirstFrame(a)
        assertEquals(emptyList<String>(), sink.openAsyncNames)
        assertTrue(sink.log.indexOf("F ActivityTracker.appStart") > sink.log.indexOf("S ActivityTracker.firstFrame HomeActivity"))
    }

    @Test
    fun `app start ends only once`() {
        planner.onProcessInstalled()
        show(a, aName)
        planner.onFirstFrame(a)
        show(b, bName)
        planner.onFirstFrame(b)
        assertEquals(1, sink.log.count { it == "F ActivityTracker.appStart" })
    }

    @Test
    fun `a declared trampoline frame does not end the app start`() {
        planner.onProcessInstalled()
        create(c, cName, trampoline = true)
        planner.onStarted(c)
        planner.onFirstFrame(c)
        assertTrue("ActivityTracker.appStart" in sink.openAsyncNames)
        show(a, aName)
        planner.onFirstFrame(a)
        assertFalse("ActivityTracker.appStart" in sink.openAsyncNames)
    }

    @Test
    fun `a process started in the background abandons the app start`() {
        planner.onProcessInstalled()
        planner.onProcessStartedInBackground()
        assertEquals(emptyList<String>(), sink.openAsyncNames)
        assertTrue("B ActivityTracker.appStart.abandoned" in sink.log)
        // A later screen is not a cold start.
        show(a, aName)
        planner.onFirstFrame(a)
        assertEquals(1, sink.log.count { it.startsWith("S ActivityTracker.appStart") })
    }

    @Test
    fun `backgrounding before the first frame abandons the app start`() {
        planner.onProcessInstalled()
        show(a, aName)
        planner.onStopped(a, false)
        assertFalse("ActivityTracker.appStart" in sink.openAsyncNames)
        assertTrue("B ActivityTracker.appStart.abandoned" in sink.log)
    }

    @Test
    fun `a stop for a configuration change does not abandon the app start`() {
        planner.onProcessInstalled()
        show(a, aName)
        planner.onStopped(a, true)
        planner.onDestroyed(a, true)
        create(b, aName, recreated = true)
        planner.onStarted(b)
        assertTrue("ActivityTracker.appStart" in sink.openAsyncNames)
        planner.onFirstFrame(b)
        assertFalse("ActivityTracker.appStart" in sink.openAsyncNames)
    }

    @Test
    fun `the timeout abandons a start that never drew`() {
        planner.onProcessInstalled()
        planner.abandonAppStart()
        assertEquals(emptyList<String>(), sink.openAsyncNames)
        planner.abandonAppStart()
        assertEquals(1, sink.log.count { it == "F ActivityTracker.appStart" })
    }

    @Test
    fun `a first frame after the app start was resolved does nothing to it`() {
        planner.onProcessInstalled()
        planner.onProcessStartedInBackground()
        val ends = sink.log.count { it == "F ActivityTracker.appStart" }
        show(a, aName)
        planner.onFirstFrame(a)
        assertEquals(ends, sink.log.count { it == "F ActivityTracker.appStart" })
    }

    // endregion

    // region Callbacks

    @Test
    fun `a callback is a synchronous section named after the class`() {
        planner.callbackBegin(TraceCallback.CREATE, aName)
        planner.callbackEnd(TraceCallback.CREATE)
        planner.callbackBegin(TraceCallback.DESTROY, bName)
        planner.callbackEnd(TraceCallback.DESTROY)
        assertEquals(
            listOf("B HomeActivity.onCreate", "E", "B DetailActivity.onDestroy", "E"),
            sink.log,
        )
    }

    @Test
    fun `an end without a begin writes nothing`() {
        planner.callbackEnd(TraceCallback.RESUME)
        assertQuiet()
    }

    @Test
    fun `a callback that never ended is closed before the next one begins`() {
        planner.callbackBegin(TraceCallback.CREATE, aName)
        planner.callbackBegin(TraceCallback.CREATE, bName)
        planner.callbackEnd(TraceCallback.CREATE)
        assertEquals(0, sink.syncDepth)
        assertEquals(listOf("B HomeActivity.onCreate", "E", "B DetailActivity.onCreate", "E"), sink.log)
    }

    @Test
    fun `a callback that began while enabled ends even if the sink got disabled`() {
        planner.callbackBegin(TraceCallback.START, aName)
        sink.enabled = false
        planner.callbackEnd(TraceCallback.START)
        assertEquals(0, sink.syncDepth)
    }

    @Test
    fun `an end for a callback that was skipped does not pop someone else's section`() {
        sink.enabled = false
        planner.callbackBegin(TraceCallback.START, aName)
        sink.enabled = true
        planner.callbackEnd(TraceCallback.START)
        assertQuiet()
    }

    @Test
    fun `a nested class keeps its binary simple name`() {
        planner.callbackBegin(TraceCallback.PAUSE, "app.ui.Outer\$InnerActivity")
        planner.callbackEnd(TraceCallback.PAUSE)
        assertEquals("B Outer\$InnerActivity.onPause", sink.log.first())
    }

    @Test
    fun `a very long class name is cut to the section name limit`() {
        val long = "p." + "X".repeat(300)
        create(a, long)
        assertTrue(sink.log.single().length - "S ".length <= 127)
        planner.onFirstFrame(a)
        assertEquals(emptyList<String>(), sink.openAsyncNames)
    }


    @Test
    fun `truncation keeps the method name and cuts the class part`() {
        val long = "p." + "X".repeat(150)
        planner.callbackBegin(TraceCallback.CREATE, long)
        planner.callbackEnd(TraceCallback.CREATE)
        val name = sink.log.first().removePrefix("B ")
        assertEquals(127, name.length)
        assertTrue(name, name.endsWith(".onCreate"))
        assertTrue(name, name.startsWith("XXXX"))
    }

    @Test
    fun `turning tracing off closes the app start without a marker and it stays closed`() {
        planner.onProcessInstalled()
        planner.onConfigurationResolved(false)
        assertEquals(listOf("S ActivityTracker.appStart", "F ActivityTracker.appStart"), sink.log)
        planner.abandonAppStart()
        assertEquals(2, sink.log.size)
    }

    @Test
    fun `turning tracing off while foreground writes the counter back to zero`() {
        show(a, aName)
        planner.onConfigurationResolved(false)
        assertEquals(
            listOf("C ActivityTracker.foreground=1", "C ActivityTracker.foreground=0"),
            sink.log.filter { it.startsWith("C") },
        )
    }

    @Test
    fun `turning tracing off writes no counter if none was ever written`() {
        planner.onConfigurationResolved(false)
        assertQuiet()
    }

    @Test
    fun `a trace session that starts mid process never claims the app is in the background`() {
        sink.enabled = false
        create(a, aName)
        planner.onStarted(a)
        sink.enabled = true
        show(b, bName)
        planner.onStopped(b, false)
        assertEquals(emptyList<String>(), sink.log.filter { it.startsWith("C") })
    }
    // endregion

    // region Per activity span

    @Test
    fun `an activity span runs from creation to its first frame`() {
        create(a, aName)
        assertEquals(listOf("S ActivityTracker.firstFrame HomeActivity"), sink.log)
        planner.onFirstFrame(a)
        assertEquals(emptyList<String>(), sink.openAsyncNames)
        planner.onStopped(a, false)
        planner.onDestroyed(a, false)
        assertEquals(listOf("S ActivityTracker.firstFrame HomeActivity", "F ActivityTracker.firstFrame HomeActivity"), sink.log)
    }

    @Test
    fun `only the first frame of an instance ends its span`() {
        create(a, aName)
        planner.onFirstFrame(a)
        planner.onFirstFrame(a)
        assertEquals(1, sink.log.count { it.startsWith("F ActivityTracker.firstFrame") })
    }

    @Test
    fun `an activity destroyed before drawing closes its span`() {
        create(a, aName)
        planner.onDestroyed(a, false)
        assertEquals(emptyList<String>(), sink.openAsyncNames)
        assertTrue("B ActivityTracker.noFirstFrame HomeActivity" in sink.log)
    }

    @Test
    fun `an activity recreated before drawing closes its span and the new instance opens its own`() {
        create(a, aName)
        planner.onStarted(a)
        planner.onStopped(a, true)
        planner.onDestroyed(a, true)
        assertEquals(emptyList<String>(), sink.openAsyncNames)
        create(b, aName, recreated = true)
        assertEquals(listOf("ActivityTracker.firstFrame HomeActivity"), sink.openAsyncNames)
    }

    @Test
    fun `an activity stopped before drawing closes its span`() {
        create(a, aName)
        planner.onStarted(a)
        planner.onStopped(a, false)
        assertEquals(emptyList<String>(), sink.openAsyncNames)
    }

    @Test
    fun `a frame for an activity created before tracing was on is ignored`() {
        sink.enabled = false
        create(a, aName)
        sink.enabled = true
        planner.onFirstFrame(a)
        planner.onPaused(a, false)
        assertQuiet()
    }

    // endregion

    // region Transitions

    private fun launchB() {
        show(a, aName)
        planner.onFirstFrame(a)
        sink.log.clear()
        planner.onPaused(a, false)
        show(b, bName)
    }

    @Test
    fun `a transition starts at the pause and ends at the first frame of the destination`() {
        launchB()
        assertEquals(
            listOf("S ActivityTracker.transition from HomeActivity", "S ActivityTracker.firstFrame DetailActivity"),
            sink.log.filter { it.startsWith("S") },
        )
        planner.onFirstFrame(b)
        assertEquals(emptyList<String>(), sink.openAsyncNames)
        assertTrue("F ActivityTracker.transition from HomeActivity" in sink.log)
    }

    @Test
    fun `a completed transition leaves a marker that names origin and destination`() {
        launchB()
        planner.onFirstFrame(b)
        assertTrue("B ActivityTracker.transition from HomeActivity to DetailActivity" in sink.log)
    }

    @Test
    fun `a cancelled transition leaves no origin and destination marker`() {
        show(a, aName)
        planner.onFirstFrame(a)
        planner.onPaused(a, false)
        planner.onResumed(a)
        assertTrue(sink.log.none { it.contains(" to ") })
    }

    // region Launch span

    private fun shownA() {
        show(a, aName)
        planner.onFirstFrame(a)
        sink.log.clear()
    }

    @Test
    fun `a launch span starts at the call and ends at the first frame of the destination`() {
        shownA()
        planner.onLaunchCall(bName)
        assertTrue("S ActivityTracker.launch DetailActivity" in sink.log)
        planner.onPaused(a, false)
        show(b, bName)
        assertTrue("ActivityTracker.launch DetailActivity" in sink.openAsyncNames)
        planner.onFirstFrame(b)
        assertFalse("ActivityTracker.launch DetailActivity" in sink.openAsyncNames)
        assertTrue("F ActivityTracker.launch DetailActivity" in sink.log)
    }

    @Test
    fun `a launch through a trampoline stays one span until the real screen draws`() {
        shownA()
        planner.onLaunchCall(cName)
        planner.onLaunchCall(bName) // the trampoline starts the real screen: same launch
        assertEquals(
            listOf("S ActivityTracker.launch TrampolineActivity"),
            sink.log.filter { it.startsWith("S ActivityTracker.launch") },
        )
        planner.onPaused(a, false)
        create(c, cName, trampoline = true)
        planner.onFirstFrame(c)
        assertTrue("ActivityTracker.launch TrampolineActivity" in sink.openAsyncNames)
        show(b, bName)
        planner.onFirstFrame(b)
        assertFalse("ActivityTracker.launch TrampolineActivity" in sink.openAsyncNames)
    }

    @Test
    fun `a launch without a known target uses the plain name`() {
        shownA()
        planner.onLaunchCall(null)
        assertTrue("S ActivityTracker.launch" in sink.log)
    }

    @Test
    fun `a launch left open is closed when the app goes to the background`() {
        shownA()
        planner.onLaunchCall(bName)
        planner.onPaused(a, false)
        planner.onStopped(a, false)
        assertEquals(emptyList<String>(), sink.openAsyncNames)
    }

    @Test
    fun `a launch call writes nothing when tracing is off`() {
        sink.enabled = false
        planner.onLaunchCall(bName)
        assertQuiet()
    }

    // endregion

    @Test
    fun `resuming the origin cancels the transition`() {
        show(a, aName)
        planner.onFirstFrame(a)
        planner.onPaused(a, false)
        planner.onResumed(a)
        assertEquals(emptyList<String>(), sink.openAsyncNames)
        assertTrue("B ActivityTracker.transition.cancelled" in sink.log)
    }

    @Test
    fun `an earlier screen coming back cancels the transition`() {
        show(a, aName)
        planner.onFirstFrame(a)
        show(b, bName)
        planner.onFirstFrame(b)
        planner.onPaused(b, false)
        planner.onResumed(a)
        assertEquals(emptyList<String>(), sink.openAsyncNames)
    }

    @Test
    fun `a screen that has not drawn yet does not cancel the transition when it resumes`() {
        launchB()
        assertTrue("ActivityTracker.transition from HomeActivity" in sink.openAsyncNames)
    }

    @Test
    fun `going to the background cancels the transition`() {
        show(a, aName)
        planner.onFirstFrame(a)
        planner.onPaused(a, false)
        planner.onStopped(a, false)
        assertEquals(emptyList<String>(), sink.openAsyncNames)
    }

    @Test
    fun `a pause caused by a configuration change starts no transition`() {
        show(a, aName)
        planner.onFirstFrame(a)
        sink.log.clear()
        planner.onPaused(a, true)
        assertQuiet()
    }

    @Test
    fun `recreating the origin cancels the transition`() {
        show(a, aName)
        planner.onFirstFrame(a)
        planner.onPaused(a, false)
        planner.onStopped(a, true)
        planner.onDestroyed(a, true)
        create(b, aName, recreated = true)
        assertFalse("ActivityTracker.transition from HomeActivity" in sink.openAsyncNames)
    }

    @Test
    fun `a trampoline without a frame is marked without completing its launch or transition`() {
        shownA()
        planner.onLaunchCall(cName)
        planner.onPaused(a, false)
        create(c, cName)
        planner.onStarted(c)
        planner.onStopped(c, false)
        assertEquals(
            listOf("ActivityTracker.launch TrampolineActivity", "ActivityTracker.transition from HomeActivity"),
            sink.openAsyncNames,
        )
        planner.onDestroyed(c, false)
        show(b, bName)
        planner.onFirstFrame(b)
        assertEquals(emptyList<String>(), sink.openAsyncNames)
        assertEquals(
            listOf("F ActivityTracker.firstFrame TrampolineActivity", "B ActivityTracker.noFirstFrame TrampolineActivity"),
            sink.log.filter { it.startsWith("F ActivityTracker.firstFrame TrampolineActivity") || it.startsWith("B ActivityTracker.noFirstFrame") },
        )
    }

    @Test
    fun `a trampoline in between does not break the transition`() {
        show(a, aName)
        planner.onFirstFrame(a)
        planner.onPaused(a, false)
        create(c, cName)
        planner.onStarted(c)
        planner.onResumed(c)
        planner.onDestroyed(c, false)
        assertTrue("ActivityTracker.transition from HomeActivity" in sink.openAsyncNames)
        show(b, bName)
        planner.onFirstFrame(b)
        assertEquals(emptyList<String>(), sink.openAsyncNames)
    }

    @Test
    fun `the frame of a declared trampoline does not complete the transition`() {
        show(a, aName)
        planner.onFirstFrame(a)
        planner.onPaused(a, false)
        create(c, cName, trampoline = true)
        planner.onStarted(c)
        planner.onFirstFrame(c)
        assertTrue("ActivityTracker.transition from HomeActivity" in sink.openAsyncNames)
    }

    @Test
    fun `only one transition is open at a time`() {
        show(a, aName)
        planner.onFirstFrame(a)
        planner.onPaused(a, false)
        show(b, bName)
        planner.onPaused(b, false)
        assertEquals(1, sink.log.count { it.startsWith("S ActivityTracker.transition") })
    }

    @Test
    fun `a transition that was never answered is dropped when the next event arrives much later`() {
        now = 0
        show(a, aName)
        planner.onFirstFrame(a)
        planner.onPaused(a, false)
        now = 11_000_000_000L
        planner.onResumed(c)
        assertFalse("ActivityTracker.transition from HomeActivity" in sink.openAsyncNames)
    }

    @Test
    fun `every activity gone cancels the transition`() {
        show(a, aName)
        planner.onFirstFrame(a)
        planner.onPaused(a, false)
        planner.onDestroyed(a, false)
        assertEquals(emptyList<String>(), sink.openAsyncNames)
    }

    // endregion

    // region Foreground

    @Test
    fun `the foreground counter follows the first start and the last stop`() {
        show(a, aName)
        assertEquals(listOf("C ActivityTracker.foreground=1"), sink.log.filter { it.startsWith("C") })
        show(b, bName)
        planner.onStopped(a, false)
        assertEquals(1, sink.log.count { it.startsWith("C") })
        planner.onStopped(b, false)
        assertEquals(
            listOf("C ActivityTracker.foreground=1", "C ActivityTracker.foreground=0"),
            sink.log.filter { it.startsWith("C") },
        )
    }

    @Test
    fun `a configuration change does not flip the foreground counter`() {
        show(a, aName)
        planner.onStopped(a, true)
        planner.onDestroyed(a, true)
        show(b, aName)
        assertEquals(listOf("C ActivityTracker.foreground=1"), sink.log.filter { it.startsWith("C") })
    }

    @Test
    fun `destroying a started activity without a stop backgrounds the app`() {
        show(a, aName)
        planner.onDestroyed(a, false)
        assertTrue("C ActivityTracker.foreground=0" in sink.log)
    }

    // endregion

    // region Balance

    /** Plays random sequences and checks that tearing everything down leaves nothing open. */
    @Test
    fun `random lifecycles never leave a section open`() {
        repeat(300) { seed ->
            val random = java.util.Random(seed.toLong())
            val s = FakeTraceSink()
            val p = TracePlanner(s) { seed * 1_000L }
            p.onProcessInstalled()
            val ids = (1L..4L).toList()
            val alive = mutableSetOf<Long>()
            repeat(40) {
                val id = ids[random.nextInt(ids.size)]
                val config = random.nextInt(4) == 0
                when (random.nextInt(11)) {
                    0 -> if (alive.add(id)) p.onCreating(id, "x.Act$id", random.nextBoolean(), random.nextInt(5) == 0)
                    1 -> if (id in alive) p.onStarted(id)
                    2 -> if (id in alive) p.onResumed(id)
                    3 -> if (id in alive) p.onPaused(id, config)
                    4 -> if (id in alive) p.onStopped(id, config)
                    5 -> if (alive.remove(id)) p.onDestroyed(id, config)
                    6, 7 -> if (id in alive) p.onFirstFrame(id)
                    8 -> p.callbackBegin(TraceCallback.values()[random.nextInt(6)], "x.Act$id")
                    9 -> p.callbackEnd(TraceCallback.values()[random.nextInt(6)])
                    10 -> if (random.nextInt(8) == 0) p.onProcessStartedInBackground()
                }
            }
            alive.toList().forEach { p.onDestroyed(it, false) }
            p.callbackEnd(TraceCallback.CREATE)
            p.abandonAppStart()
            assertEquals("seed $seed ${s.log}", emptyList<String>(), s.openAsyncNames)
            assertEquals("seed $seed ${s.log}", 0, s.syncDepth)
        }
    }

    // endregion
}
