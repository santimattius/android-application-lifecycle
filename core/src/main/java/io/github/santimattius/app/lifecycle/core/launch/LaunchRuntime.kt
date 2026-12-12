package io.github.santimattius.app.lifecycle.core.launch

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import io.github.santimattius.app.lifecycle.core.IntentSnapshot
import io.github.santimattius.app.lifecycle.core.capture.IntentSnapshots
import io.github.santimattius.app.lifecycle.core.engine.Signal

/**
 * Android binding of the launch hooks: connects the [LaunchReporter] to the signal pipeline and
 * resolves the caller. It never retains a `Context` or an `Activity`, only ids.
 */
internal object LaunchRuntime {

    private const val MAX_WRAPPER_HOPS = 8

    @Volatile
    private var submit: ((Signal) -> Unit)? = null

    @Volatile
    private var knownIdOf: ((Activity) -> Long?)? = null

    @Volatile
    private var onCall: ((String?) -> Unit)? = null

    private val emptySnapshot = IntentSnapshot(
        action = null,
        componentClassName = null,
        dataScheme = null,
        categories = emptySet(),
        flags = 0,
        extraKeys = emptySet(),
    )

    val reporter = LaunchReporter(
        sink = { submit },
        clock = SystemClock::elapsedRealtimeNanos,
        nanoTime = System::nanoTime,
        threadName = { Thread.currentThread().name },
        isMainThread = { Looper.getMainLooper().thread === Thread.currentThread() },
        onCall = { target -> onCall?.invoke(target) },
    )

    fun install(submit: (Signal) -> Unit, knownIdOf: (Activity) -> Long?, onCall: (String?) -> Unit = {}) {
        this.onCall = onCall
        this.knownIdOf = knownIdOf
        this.submit = submit
    }

    /**
     * The id of the activity behind [context], or `null` when unknown. Only the main thread can
     * look ids up, because the capture owns them there; other threads report `null`.
     */
    fun callerIdOf(context: Context?): Long? {
        val lookup = knownIdOf ?: return null
        if (Looper.getMainLooper().thread !== Thread.currentThread()) return null
        return activityOf(context)?.let(lookup)
    }

    /** Unwraps [ContextWrapper]s, at most [MAX_WRAPPER_HOPS], looking for an activity. */
    fun activityOf(context: Context?): Activity? {
        var current = context
        var hops = 0
        while (current != null) {
            if (current is Activity) return current
            if (current !is ContextWrapper || hops++ >= MAX_WRAPPER_HOPS) return null
            current = current.baseContext
        }
        return null
    }

    fun snapshots(intent: Intent?): List<IntentSnapshot> = listOf(IntentSnapshots.of(intent) ?: emptySnapshot)

    fun snapshots(intents: Array<Intent>): List<IntentSnapshot> =
        intents.map { IntentSnapshots.of(it) ?: emptySnapshot }

    /** An `IntentSender` is opaque: the fill in intent is all there is to describe the launch. */
    fun senderSnapshots(fillInIntent: Intent?): List<IntentSnapshot> = snapshots(fillInIntent)

    /**
     * Gate of the `PendingIntent.send` hooks: reports through [reporter] only when [sdkInt] is 31 or
     * more and [isActivity] holds; otherwise performs [call] directly (no tracking, nothing allocated).
     * `isActivity` is not evaluated below API 31. [sdkInt] is a parameter so tests can drive it.
     */
    internal inline fun <T> trackIfActivityPendingIntent(
        reporter: LaunchReporter,
        sdkInt: Int,
        isActivity: () -> Boolean,
        callerClass: String,
        callerMethod: String,
        crossinline callerId: () -> Long?,
        crossinline snapshots: () -> List<IntentSnapshot>,
        crossinline call: () -> T,
    ): T = if (sdkInt >= PENDING_INTENT_ACTIVITY_API && isActivity()) {
        reporter.track(callerClass, callerMethod, { callerId() }, { snapshots() }) { call() }
    } else {
        call()
    }

    /** `PendingIntent.isActivity` exists since API 31 (S). */
    const val PENDING_INTENT_ACTIVITY_API = 31
}
