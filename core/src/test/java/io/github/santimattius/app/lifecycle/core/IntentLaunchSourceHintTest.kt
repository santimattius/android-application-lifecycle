package io.github.santimattius.app.lifecycle.core

import org.junit.Assert.assertEquals
import org.junit.Test

class IntentLaunchSourceHintTest {
    @Test fun classifiesIntentShapeForBothDeliveryPaths() {
        val cases = listOf(
            Triple("android.intent.action.MAIN", setOf("android.intent.category.LAUNCHER"), IntentLaunchSourceHint.LAUNCHER_LIKE),
            Triple("android.intent.action.VIEW", setOf("android.intent.category.BROWSABLE"), IntentLaunchSourceHint.DEEP_LINK_LIKE),
            Triple("android.intent.action.MAIN", emptySet(), IntentLaunchSourceHint.UNKNOWN),
            Triple("android.intent.action.VIEW", emptySet(), IntentLaunchSourceHint.UNKNOWN),
            Triple(null, emptySet(), IntentLaunchSourceHint.UNKNOWN),
        )
        for (source in IntentSource.values()) for ((action, categories, expected) in cases) {
            val snapshot = IntentSnapshot(action, "Target", "https", categories, 0, emptySet())
            val event = LifecycleEvent.IntentReceived(1, ActivityRef(1, "Target"), snapshot, source)
            assertEquals(expected, event.launchSourceHint)
            assertEquals(source, event.copy().source)
        }
    }

    @Test fun rejectsMissingOrBlankScheme() {
        for (scheme in listOf(null, "", "  ")) {
            val snapshot = IntentSnapshot("android.intent.action.VIEW", null, scheme, setOf("android.intent.category.BROWSABLE"), 0, emptySet())
            assertEquals(IntentLaunchSourceHint.UNKNOWN, LifecycleEvent.IntentReceived(1, ActivityRef(1, "Target"), snapshot, IntentSource.CREATE).launchSourceHint)
        }
    }
}
