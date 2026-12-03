package io.github.santimattius.app.lifecycle.core.capture

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.ViewTreeObserver
import android.view.Window
import androidx.annotation.RequiresApi
import io.github.santimattius.app.lifecycle.core.engine.Signal
import io.github.santimattius.app.lifecycle.core.tracing.TracePlanner

/**
 * Reports the first frame an activity draws, as a [Signal.FirstFrame].
 *
 * API 26+: `Window.addOnFrameMetricsAvailableListener` on a background thread (below API 29 the first callback counts, see
 * [FrameMetricsListener]). The frame end is
 * the intended vsync plus the total duration, so it is the moment the frame was finished, and
 * nothing runs on the main thread.
 *
 * API 24-25, or while the frame thread is not ready: `FIRST_DRAW_FRAME` is unavailable, so a one shot `OnDrawListener` is used. It fires on
 * the main thread when the first draw begins, so it underestimates the first frame.
 */
internal class FirstFrameObserver(
    private val clock: () -> Long,
    private val submit: (Signal) -> Unit,
    private val trace: TracePlanner,
) {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var frameHandler: Handler? = null

    /**
     * Starts the thread that receives frame metrics. Call it off the main thread: waiting for the
     * looper of a new thread would block the caller. Until it is done, activities fall back to
     * the draw listener.
     */
    fun prepare() {
        val thread = HandlerThread("activity-tracker-frames").apply { isDaemon = true }
        thread.start()
        frameHandler = Handler(thread.looper)
    }

    /** Main thread only. Call once per activity instance, before its window draws. */
    fun observe(activity: Activity, instanceId: Long) {
        try {
            val handler = frameHandler
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && handler != null) {
                val listener = FrameMetricsListener(instanceId, submit, trace, mainHandler)
                activity.window.addOnFrameMetricsAvailableListener(listener, handler)
            } else {
                observeWithDrawListener(activity.window.decorView, instanceId)
            }
        } catch (_: Exception) {
            // Observing is best effort: the activity still works without its first frame.
        }
    }

    /**
     * Before the decor view is attached its `ViewTreeObserver` is a standalone one. A draw listener
     * added to it at that point was never called on API 24 (verified on a device: no first frame
     * was reported), so the listener is added once the view is attached, to the observer that
     * dispatches the draws.
     */
    private fun observeWithDrawListener(decor: android.view.View, instanceId: Long) {
        val listener = DrawListener(decor, instanceId, clock, submit, trace)
        if (decor.isAttachedToWindow) {
            decor.viewTreeObserver.addOnDrawListener(listener)
            return
        }
        decor.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: android.view.View) {
                view.removeOnAttachStateChangeListener(this)
                view.viewTreeObserver.addOnDrawListener(listener)
            }

            override fun onViewDetachedFromWindow(view: android.view.View) = Unit
        })
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private class FrameMetricsListener(
        private val instanceId: Long,
        private val submit: (Signal) -> Unit,
        private val trace: TracePlanner,
        private val mainHandler: Handler,
    ) : Window.OnFrameMetricsAvailableListener {

        @Volatile
        private var done = false

        /**
         * `FIRST_DRAW_FRAME` is never set on API 26-28 (verified on API 28: the first frame of a
         * window reports 0). The listener is added before the window draws, so below API 29 its
         * first callback is that first frame.
         */
        private fun isFirstFrame(frameMetrics: FrameMetrics): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                frameMetrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L

        override fun onFrameMetricsAvailable(
            window: Window,
            frameMetrics: FrameMetrics,
            dropCountSinceLastInvocation: Int,
        ) {
            if (done || !isFirstFrame(frameMetrics)) return
            done = true
            // The trace section cannot be backdated, so it ends now, as soon as the frame is known.
            trace.onFirstFrame(instanceId)
            val frameEndMonotonic = frameMetrics.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP) +
                frameMetrics.getMetric(FrameMetrics.TOTAL_DURATION)
            // FrameMetrics uses CLOCK_MONOTONIC (System.nanoTime) and the library uses the boot
            // clock; the offset between them is measured now, right after the frame.
            val offset = SystemClock.elapsedRealtimeNanos() - System.nanoTime()
            submit(Signal.FirstFrame(frameEndMonotonic + offset, instanceId))
            // Removing from the frame thread, inside the callback, is not safe.
            mainHandler.post {
                try {
                    window.removeOnFrameMetricsAvailableListener(this)
                } catch (_: Exception) {
                    // The window is already gone.
                }
            }
        }
    }

    private class DrawListener(
        private val decor: android.view.View,
        private val instanceId: Long,
        private val clock: () -> Long,
        private val submit: (Signal) -> Unit,
        private val trace: TracePlanner,
    ) : ViewTreeObserver.OnDrawListener {

        private var done = false

        override fun onDraw() {
            if (done) return
            done = true
            trace.onFirstFrame(instanceId)
            submit(Signal.FirstFrame(clock(), instanceId))
            // A listener must not be removed while the tree is dispatching to it.
            decor.post {
                val observer = decor.viewTreeObserver
                if (observer.isAlive) observer.removeOnDrawListener(this)
            }
        }
    }
}
