package io.github.santimattius.app.lifecycle.core.capture

import android.content.Intent
import io.github.santimattius.app.lifecycle.core.IntentSnapshot

/** Builds [IntentSnapshot]s on the main thread. Extras are never read: unparceling is costly. */
internal object IntentSnapshots {

    fun of(intent: Intent?): IntentSnapshot? {
        if (intent == null) return null
        return try {
            IntentSnapshot(
                action = intent.action,
                componentClassName = intent.component?.className,
                dataScheme = intent.data?.scheme,
                categories = intent.categories?.let { HashSet(it) } ?: emptySet(),
                flags = intent.flags,
                extraKeys = emptySet(),
            )
        } catch (_: Exception) {
            null
        }
    }
}
