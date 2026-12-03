package io.github.santimattius.app.lifecycle.core.capture

import android.app.ActivityManager.RunningAppProcessInfo as Info
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundStartTest {

    @Test
    fun `processes that are on screen or perceptible are not background starts`() {
        listOf(
            Info.IMPORTANCE_FOREGROUND,
            Info.IMPORTANCE_FOREGROUND_SERVICE,
            Info.IMPORTANCE_VISIBLE,
            // Its value is 325 since API 28, above the background threshold, so it is explicit.
            Info.IMPORTANCE_TOP_SLEEPING,
            Info.IMPORTANCE_TOP_SLEEPING_PRE_28,
        ).forEach { assertFalse("importance $it", BackgroundStart.isBackground(it)) }
    }

    @Test
    fun `processes doing background work are background starts`() {
        listOf(
            Info.IMPORTANCE_PERCEPTIBLE,
            Info.IMPORTANCE_SERVICE,
            Info.IMPORTANCE_CANT_SAVE_STATE,
            Info.IMPORTANCE_CACHED,
            Info.IMPORTANCE_GONE,
        ).forEach { assertTrue("importance $it", BackgroundStart.isBackground(it)) }
    }
}
