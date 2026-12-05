package io.github.santimattius.app.lifecycle.core.capture

import android.app.Activity
import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import io.github.santimattius.app.lifecycle.core.ActivityTrackerConfiguration
import io.github.santimattius.app.lifecycle.core.EventDispatcher
import io.github.santimattius.app.lifecycle.core.engine.LifecycleEngine
import io.github.santimattius.app.lifecycle.core.engine.Signal
import io.github.santimattius.app.lifecycle.core.launch.LaunchRuntime
import io.github.santimattius.app.lifecycle.core.runtime.ConfigurationResolver
import io.github.santimattius.app.lifecycle.core.runtime.DeferredExecutor
import io.github.santimattius.app.lifecycle.core.runtime.ProcessClock
import io.github.santimattius.app.lifecycle.core.runtime.SignalPipeline
import io.github.santimattius.app.lifecycle.core.tracing.AndroidTraceSink
import io.github.santimattius.app.lifecycle.core.tracing.TracePlanner
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/** Wires the capture, the engine, the dispatcher and the lazy configuration together. */
internal object CaptureInstaller {

    /** Longer than any sensible cold start, so a section for a process without screens ends. */
    private const val APP_START_TIMEOUT_MILLIS = 30_000L

    fun install(
        application: Application,
        explicit: ActivityTrackerConfiguration?,
        dispatcher: EventDispatcher,
        eventExecutor: DeferredExecutor,
        onError: (Throwable) -> Unit,
    ): ConfigurationResolver {
        val clock = SystemClock::elapsedRealtimeNanos
        val installedAt = clock()
        val processStart = ProcessClock.processStartNanos(
            nowNanos = installedAt,
            nowMillis = SystemClock.elapsedRealtime(),
            processStartMillis = Process.getStartElapsedRealtime(),
        )
        val worker = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "activity-tracker-engine").apply { isDaemon = true }
        }

        // Traces the app start from here, the earliest moment the library runs. The explicit
        // configuration is known now, so a disabled tracer does not even begin a section.
        val trace = TracePlanner(AndroidTraceSink, clock)
        explicit?.let { trace.onConfigurationResolved(it.isTracingEnabled) }
        val mainHandler = Handler(Looper.getMainLooper())
        val startTimeout = Runnable(trace::abandonAppStart)
        if (trace.onProcessInstalled()) {
            // A process that never draws would leave the section open.
            mainHandler.postDelayed(startTimeout, APP_START_TIMEOUT_MILLIS)
        }

        val pipeline = SignalPipeline(LifecycleEngine(processStart), dispatcher, worker, onError)

        val trampolinePredicate = AtomicReference<(Activity) -> Boolean> { false }
        val resolver = ConfigurationResolver(
            explicit = explicit,
            application = { application },
            onResolved = { configuration ->
                trace.onConfigurationResolved(configuration.isTracingEnabled)
                if (!configuration.isTracingEnabled) mainHandler.removeCallbacks(startTimeout)
                trampolinePredicate.set(configuration.trampolinePredicate)
                eventExecutor.delegate = configuration.eventExecutor
                dispatcher.start(configuration.eventListeners)
            },
            onError = onError,
        )

        // First in the queue, so the engine knows how the process started before any activity.
        // The importance is read on the worker to keep the binder call off the main thread.
        pipeline.submit {
            if (BackgroundStart.isBackgroundStart()) {
                trace.onProcessStartedInBackground()
                Signal.ProcessStartedInBackground(installedAt)
            } else {
                null
            }
        }

        val firstFrame = FirstFrameObserver(clock, pipeline::submit, trace)
        worker.execute(firstFrame::prepare)

        val capture = ActivityLifecycleCapture(
            clock = clock,
            submit = pipeline::submit,
            firstFrame = firstFrame,
            declaredTrampoline = trampolinePredicate::get,
            beforeCallback = resolver::resolve,
            trace = trace,
        )
        application.registerActivityLifecycleCallbacks(capture)
        LaunchRuntime.install(submit = pipeline::submit, knownIdOf = capture::knownIdOf, onCall = trace::onLaunchCall)

        if (explicit != null) {
            resolver.resolve()
        } else {
            // Runs after Application.onCreate, which is part of the same main thread message that
            // installs the content providers.
            mainHandler.post(resolver::resolve)
        }
        return resolver
    }
}
