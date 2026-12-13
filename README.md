# Activity Tracker

[![JitPack](https://jitpack.io/v/santimattius/android-application-lifecycle.svg)](https://jitpack.io/#santimattius/android-application-lifecycle)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](#license)

Activity Tracker observes an Android application and its activities and reports typed events to your listeners: cold start, foreground and background, activity states, first frames, received intents, launch requests and finished navigations. It needs no changes in your activities and keeps all work off the main thread.

> **Status: alpha.** The API and the plugin DSL may change between alpha tags.

## Features

- **App state**: `AppStarted`, `AppForegrounded` and `AppBackgrounded`, without `ProcessLifecycleOwner` and without delays.
- **Activity lifecycle**: `ActivityStateChanged` with the callback duration, `FirstFrameDrawn`, and `IntentReceived` (on creation or `onNewIntent`).
- **Navigation**: `ActivityLaunchRequested` and `TransitionCompleted`, with origin, destination, trampolines and total duration.
- **Gradle plugin**: rewrites `startActivity`-style calls at build time so launches can be observed.
- **Tracing**: system trace sections for Perfetto and Macrobenchmark.
- **Low main-thread cost**: the main thread only snapshots small immutable values; see [Main thread cost](#main-thread-cost).

## Installation

Artifacts are published through [JitPack](https://jitpack.io) from alpha tags (for example `v0.1.0-alpha02`). Replace `<tag>` with the tag you want.

**1. Repositories and plugin resolution** in `settings.gradle.kts`. JitPack serves the plugin artifact under a different group from Gradle's default plugin marker coordinates, so the plugin id is mapped to its artifact:

```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
        maven("https://jitpack.io")
    }
    resolutionStrategy {
        eachPlugin {
            if (requested.id.id == "io.github.santimattius.activity-tracker") {
                useModule("com.github.santimattius.android-application-lifecycle:activity-tracker-gradle-plugin:${requested.version}")
            }
        }
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}
```

**2. Runtime library and plugin** in your application module:

```kotlin
plugins {
    id("com.android.application")
    id("io.github.santimattius.activity-tracker") version "<tag>"
}

dependencies {
    implementation("com.github.santimattius.android-application-lifecycle:core:<tag>")
}
```

Without the plugin, launch origins are always `INFERRED` and no `ActivityLaunchRequested` is emitted. The build fails with a clear message when the runtime library is not on the app's classpath, or when it lacks a launch hook the plugin rewrites calls to (for example a `core` older than the plugin). Use the same `<tag>` for the plugin and `core`. Apply the plugin to the application module only.

See the [standalone JitPack consumer](samples/jitpack-consumer/) for a minimal Android app that uses the published plugin and runtime.

## Quick start

Listen to events from anywhere:

```kotlin
ActivityTracker.addEventListener { event ->
    when (event) {
        is LifecycleEvent.AppForegrounded -> Log.d("AppLifecycle", "App in foreground")
        is LifecycleEvent.AppBackgrounded -> Log.d("AppLifecycle", "App in background")
        else -> Unit
    }
}
```

Or configure the tracker by implementing `ActivityTrackerConfiguration.Provider` in your `Application`:

```kotlin
class MainApplication : Application(), ActivityTrackerConfiguration.Provider {
    override val activityTrackerConfiguration = ActivityTrackerConfiguration.Builder()
        .addEventListener { event -> Log.d("ActivityTracker", event.toString()) }
        .setTrampolinePredicate { activity -> activity is SplashRouterActivity } // optional
        .setTracingEnabled(true)                                                 // default
        .build()
}
```

Listeners run on a background executor (`setEventExecutor` to change it), never on the main thread. More listeners can be added later with `ActivityTracker.addEventListener(listener)`, which returns an `AutoCloseable`.

To see the events in the repository's `app` demo, run `adb logcat -s MainApplication:D` and navigate between screens. The demo does not install `ActivityBlocker` or a StrictMode thread policy at startup.

## Configuration

### Initialization

By default the tracker starts before `Application.onCreate` through an App Startup initializer (`ActivityTrackerInitializer`, merged from the library manifest). To start it manually, remove that entry and call `initialize` as early as possible:

```xml
<provider
    android:name="androidx.startup.InitializationProvider"
    android:authorities="${applicationId}.androidx-startup"
    tools:node="merge">
    <meta-data
        android:name="io.github.santimattius.app.lifecycle.core.ActivityTrackerInitializer"
        tools:node="remove" />
</provider>
```

```kotlin
override fun onCreate() {
    super.onCreate()
    ActivityTracker.initialize(this, optionalConfiguration)
}
```

### Plugin DSL

```kotlin
activityTracker {
    enabled = true                       // master switch, default true
    includeReleaseVariants = false       // default: only debuggable variants are instrumented
    instrumentDependencies = true        // default: dependency classes too, false = this project only
    excludes += "com.example.generated"  // package prefixes never rewritten (compose, kotlin, kotlinx, org.jetbrains by default)
}
```

Only the main variants of an application module are instrumented (not unit-test or androidTest components, and no dynamic features).

## Observability

`IntentReceived.launchSourceHint` describes intent shape only, never a verified source. MAIN with LAUNCHER is `LAUNCHER_LIKE`; VIEW with BROWSABLE and a nonblank scheme is `DEEP_LINK_LIKE`. Everything else is `UNKNOWN`, including a plain explicit notification PendingIntent. `source` still describes delivery through creation or `onNewIntent`.

### Tracing

When tracing is enabled, the tracker writes system trace sections (visible in Perfetto, measurable with Macrobenchmark `TraceSectionMetric`; they cost a flag read when no trace is recording):

| Slice | Meaning |
|-------|---------|
| `ActivityTracker.appStart` | initializer to the first frame of the first activity |
| `ActivityTracker.firstFrame <Class>` | activity creation to its first observed frame, or until the activity stops or is destroyed without one |
| `ActivityTracker.noFirstFrame <Class>` | marker at the end of a `firstFrame` slice when no frame was observed before it closed |
| `ActivityTracker.launch <Class>` | an instrumented `startActivity` call to the first frame of the first real screen; one span for a whole chain through trampolines. It starts before the system sees the intent, which `transition` cannot do |
| `ActivityTracker.transition from <Class>` | pause of the origin to the first frame of the destination |
| `ActivityTracker.transition from <Origin> to <Destination>` | marker at the end of a completed transition, naming both screens (the span above cannot, the destination is unknown when it opens) |
| `ActivityTracker.transition.cancelled` | marker, a transition that never reached a first frame |
| `ActivityTracker.appStart.abandoned` | marker, the app start was abandoned |
| `ActivityTracker.foreground` | counter, 1 while some activity is started |

#### Launch phases and main thread state

`docs/perfetto/launch-phases.sql` splits every `ActivityTracker.launch` span into phases (call to system_server, to the pause of the origin, to the bind of the activity in `ActivityThread`, to the first frame) and sums the state of the app main thread (Running, Runnable, Sleeping) until the bind. Record with the atrace tags of your package and the scheduler, for example `record_android_trace -a <your.package> sched gfx view am wm`, then run the file in the Query (SQL) page of ui.perfetto.dev. For a trampoline that never draws, `noFirstFrame` marks its `firstFrame` slice as incomplete. Do not read that slice as time to a frame; use the launch phases to see the cost of each step in the chain.

### Main thread cost

The main thread only snapshots small immutable values and enqueues them; the engine, the dispatcher and the listeners run on a background worker. `MainThreadCostTest` (androidTest of `:core`) measures this per call, on the main thread, against the real capture, pipeline, engine, trace planner and first frame observer. It is skipped unless `runBenchmarks=true` is passed, so the normal device test run stays fast.

#### Physical device: Moto g05

At baseline revision `85bee4e`, `MainThreadCostTest` ran with `runBenchmarks=true` on a Moto g05 (API 35, Android 15, build VVTAS35.51-158-2), using the same debug instrumentation APK for four local runs in off–on–on–off order. Each run covered five methods; `expectTrace` was asserted, with the `view` category and target package selected for on captures. AC power and 100% battery were reported; the battery sensor reported 29–32 °C. No phone settings were changed, and there was no CPU affinity or thermal control.

The table gives microseconds as p50 / p95 / p99: each component is the median of the two run percentiles, not a pooled percentile. Timer overhead is included (timer floor p50: 0.46 us off, 0.31 us on). These are controlled capture costs from two runs per condition, not a generic device ranking.

| Main-thread measurement | Trace off | Trace on |
|---|---:|---:|
| PostStarted | 42.12 / 82.62 / 145.81 | 85.85 / 250.04 / 435.27 |
| All 19 callbacks, sum per lifecycle | 157.23 / 265.12 / 387.15 | 543.35 / 1296.58 / 2326.23 |
| Launch hook, activity caller | 20.46 / 91.54 / 188.12 | 22.77 / 96.96 / 188.04 |
| FrameMetrics registration | 42.46 / 91.08 / 184.54 | 43.85 / 107.08 / 1407.19 |
| Enqueue to parked worker | 132.96 / 198.50 / 264.23 | 130.46 / 181.08 / 251.96 |

FrameMetrics on-run p99 values ranged from 121.231 to 2693.153 us, so the tail has limited interpretability. The launch hook is a microbenchmark including a no-op original call, not end-to-end launch time. Both on captures had matched S/F `ActivityTracker.launch ActivityB` markers. Separately, the real `LaunchHooksDeviceTest` A→B passed and its trace recorded matched launch begin/end and an A→B transition marker; it was not a performance sample.

Exact reports: [off-1](docs/benchmarks/moto-g05-api35/off-1.txt), [on-1](docs/benchmarks/moto-g05-api35/on-1.txt), [on-2](docs/benchmarks/moto-g05-api35/on-2.txt), [off-2](docs/benchmarks/moto-g05-api35/off-2.txt).

#### Historical emulator measurements

Measured on an API 35 arm64 emulator (Pixel 9 AVD), 3000 lifecycles, tracing off; each figure includes about 40-80 ns of timer overhead:

| Call on the main thread | p50 | p95 | p99 | Allocation |
|-------------------------|-----|-----|-----|------------|
| Any single lifecycle callback (19 callbacks) | 0.1-2.9 us | 0.4-37 us | 0.5-190 us | 0-16 objects (up to 0.55 KB) |
| Whole lifecycle (all 19 callbacks) | 13.8 us | 101 us | 384 us | - |
| Launch hook, caller is an activity | 1.5 us | 2.8 us | 7.0 us | 12 objects, 248 B |
| Launch hook, tracker not initialized | 0.08 us | 0.08 us | 0.5 us | 3 objects, 48 B |
| First frame listener registration (FrameMetrics) | 6.8 us | 53 us | 287 us | - |
| Enqueue to a parked worker (thread wake included) | 38 us | 48 us | 111 us | - |

`PostStarted` registers the first frame listener once per activity. Run the benchmark with:

```
./gradlew :core:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.runBenchmarks=true \
  -Pandroid.testInstrumentationRunnerArguments.class=io.github.santimattius.app.lifecycle.core.MainThreadCostTest
adb logcat -d -s MainThreadCost
```

The results go to logcat (tag `MainThreadCost`) and to `main-thread-cost-trace-<on|off>.txt` in the external files directory of the test app (Gradle uninstalls the app afterwards; use `adb shell am instrument -w -e runBenchmarks true ...` to keep the file). To measure with tracing on, start a trace session for the test package before the run and stop it after, for example `adb shell atrace --async_start -a io.github.santimattius.app.lifecycle.core.test view` ... `adb shell atrace --async_stop -o /dev/null`, and add `-Pandroid.testInstrumentationRunnerArguments.expectTrace=on` so the run fails if the session was not active.

## Limitations

- Launch detection is best effort. Calls that the plugin does not rewrite are not seen: method references to `startActivity`, `super` calls, reflection and launches from outside the app. The plugin rewrites `Context` and `Activity` launch methods (including `startActivityFromChild`, `startIntentSenderFromChild` and `startActivityFromFragment`), androidx `Fragment` and framework `android.app.Fragment` launches, and `PendingIntent.send`.
- `PendingIntent.send` is reported only on API 31+ when `PendingIntent.isActivity()` is true; on API 24–30, and for broadcast or service `PendingIntent`s, nothing is reported. The destination is unknown at the call site, so the snapshot holds only the fill-in intent, if any. `send` returns before the activity starts, so `callDurationNanos` covers only the dispatch, and a launch the system blocks (for example a background activity start) is still reported and never retracted.
- On API 25–27 and API 35 emulators, tapping a notification that directly opens an activity after the app has moved to the background emitted `FirstFrameDrawn` for the destination but no `TransitionCompleted`.
- Caller class and method names in `ActivityLaunchRequested` are baked at build time, before R8. They keep the pre-obfuscation names (retracing with `mapping.txt` is not needed for them, but they may not match names in later stack traces). `ActivityRef.className` is the runtime class name, so it is obfuscated for classes R8 renames; activities declared in the manifest keep their names.
- A launch made from a background thread is reported before it is performed (`callDurationNanos` is -1) and the origin of its transition is `INFERRED` from the lifecycle, not `INSTRUMENTED`.
- `ActivityRef.taskId` is resolved on the background worker, never on the main thread (reading it is a binder call), shortly after the activity is created. It is a snapshot: it is `-1` (unknown) if the activity is already gone by then or the call fails.
- The core device suite has been exercised on API 24–28 and API 35 emulators, including first-frame reporting and trampoline transitions. On API 25, the Gradle task reported zero tests, so the test APK was run directly with `adb shell am instrument`. On API 24-25, the first-frame timestamp marks the beginning of drawing, not frame completion; on API 26-28, it uses the first delivered frame-metrics callback, which can miss earlier frames if callbacks are dropped.
- Foreground continuity is preserved while a linked, newly created activity awaits its first start or a successor. If it never starts, hands off, or is destroyed, background detection remains pending.
- The end of the first-frame tracing slices lags the real frame by roughly 4-20 ms.

## Migration

The legacy `ApplicationLifecycle` and `ApplicationLifecycleObserver` classes, and the `api` dependency on `androidx.lifecycle:lifecycle-process`, were removed from `core`. Foreground and background are now reported as `LifecycleEvent.AppForegrounded` and `LifecycleEvent.AppBackgrounded` through `ActivityTracker` listeners (`ActivityTrackerConfiguration.Builder.addEventListener` or `ActivityTracker.addEventListener`). Unlike `ProcessLifecycleOwner`, these events are not delayed, and a configuration change emits neither. If your app still uses `ProcessLifecycleOwner`, declare `androidx.lifecycle:lifecycle-process` yourself.

## Repository layout

| Module | Purpose |
|--------|---------|
| `core` | Runtime library (`core` artifact) |
| `gradle-plugin` | Gradle plugin, an included build (`activity-tracker-gradle-plugin` artifact) |
| `app` | Demo application, with lifecycle recommendations and examples |

Pull requests run two independent checks: the plugin unit and functional tests (`./gradlew -p gradle-plugin test functionalTest`) and the core unit tests (`./gradlew :core:testDebugUnitTest`). Run the same commands locally to reproduce a CI failure.

## Related articles and examples

The original examples live in their own branches, frozen at the state each article describes. They predate Activity Tracker and are not maintained.

| Article | Example branch |
|---------|----------------|
| [Foreground and Background Events in Android: How Can You Effectively Identify Them?](https://medium.com/@santimattius/detect-when-our-app-is-sent-to-the-foreground-or-background-on-android-how-can-you-effectively-fb9e539796ea) | [`detecting-foreground-and-background-events`](https://github.com/santimattius/android-application-lifecycle/tree/detecting-foreground-and-background-events) |
| [Stop Override Activity/Fragment Lifecycle Methods in Android](https://medium.com/@santimattius/stop-override-activity-fragment-lifecycle-methods-in-android-b0e0bb2b5748) | [`stop-override-lifecycle-methods-in-android`](https://github.com/santimattius/android-application-lifecycle/tree/stop-override-lifecycle-methods-in-android) |

## Contributing

Improvements are welcome. Open an issue or a pull request describing the change; use Conventional Commits and include tests and docs with the behavior.

## License

This repository is licensed under the MIT License.
