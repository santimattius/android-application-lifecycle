package io.github.santimattius.app.lifecycle.core.engine

import io.github.santimattius.app.lifecycle.core.OriginSource
import org.junit.Assert.assertEquals
import org.junit.Test

class LaunchRetractionTest {

    private val scenario = EngineScenario()

    private fun EngineScenario.callerShown() = show(100, 1)

    @Test
    fun `a launch submitted before the target is created links the transition`() = with(scenario) {
        callerShown()
        // Off the main thread the launch is queued before the system delivers it to the main thread.
        launch(200, caller = null, target = "Screen2", launchId = 1, duration = -1)
        preCreate(205, 2)
        create(205, 2)
        start(206, 2)
        resume(207, 2)
        frame(208, 2)

        assertEquals(1, transitions().size)
        // The launch had no caller id, so the caller is inferred, but the launch was consumed.
        assertEquals(0, engine.pendingLaunchCount)
    }

    @Test
    fun `a launch with a caller id is instrumented when submitted early`() = with(scenario) {
        callerShown()
        launch(200, caller = 1, target = "Screen2", launchId = 1, duration = -1)
        preCreate(205, 2)
        create(205, 2)
        start(206, 2)
        resume(207, 2)
        frame(208, 2)

        assertEquals(OriginSource.INSTRUMENTED, transitions().single().originSource)
    }

    @Test
    fun `retracting a pending launch removes it`() = with(scenario) {
        callerShown()
        launch(200, caller = 1, target = "Screen2", launchId = 7, duration = -1)
        assertEquals(1, engine.pendingLaunchCount)

        retract(201, launchId = 7)

        assertEquals(0, engine.pendingLaunchCount)
    }

    @Test
    fun `a retracted launch does not claim a later unrelated screen`() = with(scenario) {
        callerShown()
        launch(200, caller = 1, target = null, launchId = 7, duration = -1)
        retract(201, launchId = 7)
        pause(300, 1)
        show(301, 2)

        // Whatever the link is, it is not the retracted launch.
        assertEquals(OriginSource.INFERRED, transitions().single().originSource)
    }

    @Test
    fun `retracting only removes the launch with that id`() = with(scenario) {
        callerShown()
        launch(200, caller = 1, target = "Screen2", launchId = 7, duration = -1)
        launch(201, caller = 1, target = "Screen3", launchId = 8, duration = -1)

        retract(202, launchId = 7)

        assertEquals(1, engine.pendingLaunchCount)
    }

    @Test
    fun `retraction after the launch was consumed is a no-op`() = with(scenario) {
        callerShown()
        launch(200, caller = 1, target = "Screen2", launchId = 7, duration = -1)
        create(205, 2)
        assertEquals(0, engine.pendingLaunchCount)
        start(206, 2)
        resume(207, 2)
        frame(208, 2)

        retract(209, launchId = 7)

        assertEquals(0, engine.pendingLaunchCount)
        assertEquals(OriginSource.INSTRUMENTED, transitions().single().originSource)
    }
}
