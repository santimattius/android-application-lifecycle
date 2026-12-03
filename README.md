# Android Application Lifecycle

This repository contains examples of the application lifecycle in Android, including how to identify foreground and background events, as well as strategies to avoid overriding lifecycle methods in `Activity` and `Fragment`.

## Contents

- **Detecting Foreground and Background Events**
- **Using LifecycleOwner and LifecycleObserver** to avoid overriding lifecycle methods
- **Activity lifecycle and launch tracking library** (`core` module)

## Example 1: Detect Foreground and Background in an Application

The `core` module reports foreground and background transitions as typed events, so no `ProcessLifecycleOwner` is needed:

```kotlin
ActivityTracker.addEventListener { event ->
    when (event) {
        is LifecycleEvent.AppForegrounded -> Log.d("AppLifecycle", "App in foreground")
        is LifecycleEvent.AppBackgrounded -> Log.d("AppLifecycle", "App in background")
        else -> Unit
    }
}
```

See "Activity lifecycle and launch tracking library" below for setup.

More details in the article: [Foreground and Background Events in Android: How Can You Effectively Identify Them?](https://medium.com/@santimattius/detect-when-our-app-is-sent-to-the-foreground-or-background-on-android-how-can-you-effectively-fb9e539796ea)

---

## Example 2: Avoid Overriding Lifecycle Methods in Activity/Fragment
Instead of overriding methods like `onResume()` or `onPause()`, we can use a `LifecycleObserver` within the `ViewModel`:

```kotlin
class MyViewModel : ViewModel(), DefaultLifecycleObserver {
    override fun onResume(owner: LifecycleOwner) {
        Log.d("MyViewModel", "Screen in foreground")
    }

    override fun onPause(owner: LifecycleOwner) {
        Log.d("MyViewModel", "Screen in background")
    }
}
```

And register it in `Fragment`:

```kotlin
class MyFragment : Fragment() {
    private val viewModel: MyViewModel by viewModels()
    
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        lifecycle.addObserver(viewModel)
    }
}
```

More details in the article: [Stop Override Activity/Fragment Lifecycle Methods in Android]()

## Activity lifecycle and launch tracking library

The `core` module observes the application and its activities and reports typed events to your listeners. It needs no changes in your activities.

It observes: cold start (`AppStarted`), foreground/background (`AppForegrounded`, `AppBackgrounded`), activity states (`ActivityStateChanged`, with the callback duration), first frames (`FirstFrameDrawn`), received intents (`IntentReceived`, on creation or `onNewIntent`), launch requests (`ActivityLaunchRequested`) and finished navigations (`TransitionCompleted`, with origin, destination, trampolines and total duration).

### Setup

1. Add the dependency: `implementation(project(":core"))`.
2. Apply the Gradle plugin, which rewrites `startActivity`-style calls at build time so launches can be observed (without it, origins are always `INFERRED` and no `ActivityLaunchRequested` is emitted):

```kotlin
plugins {
    id("io.github.santimattius.app.lifecycle.launch-tracking")
}
```

The plugin is resolved here through `pluginManagement { includeBuild("gradle-plugin") }` in `settings.gradle.kts`. The build fails with a clear message when the runtime library is not on the app's classpath.

3. Optionally configure the tracker by implementing `ActivityTrackerConfiguration.Provider` in your `Application`:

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

### Tracing

When tracing is enabled, the tracker writes system trace sections (visible in Perfetto, measurable with Macrobenchmark `TraceSectionMetric`; they cost a flag read when no trace is recording):

| Slice | Meaning |
|-------|---------|
| `ActivityTracker.appStart` | initializer to the first frame of the first activity |
| `ActivityTracker.firstFrame <Class>` | activity creation to its first frame |
| `ActivityTracker.transition from <Class>` | pause of the origin to the first frame of the destination |
| `ActivityTracker.transition.cancelled` | marker, a transition that never reached a first frame |
| `ActivityTracker.appStart.abandoned` | marker, the app start was abandoned |
| `ActivityTracker.foreground` | counter, 1 while some activity is started |

### Plugin DSL

```kotlin
launchTracking {
    enabled.set(true)                    // master switch, default true
    includeReleaseVariants.set(false)    // default: only debuggable variants are instrumented
    instrumentDependencies.set(true)     // default: dependency classes too, false = this project only
    excludes.add("com.example.generated") // package prefixes never rewritten (compose, kotlin, kotlinx, org.jetbrains by default)
}
```

Only the main variants of an application module are instrumented (not unit-test or androidTest components, and no dynamic features).

### Main thread cost

The main thread only snapshots small immutable values and enqueues them; the engine, the dispatcher and the listeners run on a background worker. `MainThreadCostTest` (androidTest of `:core`) measures this per call, on the main thread, against the real capture, pipeline, engine, trace planner and first frame observer. It is skipped unless `runBenchmarks=true` is passed, so the normal device test run stays fast.

Measured on an API 35 arm64 emulator (Pixel 9 AVD), 3000 lifecycles, tracing off; each figure includes about 40-80 ns of timer overhead:

| Call on the main thread | p50 | p95 | p99 | Allocation |
|-------------------------|-----|-----|-----|------------|
| Any single lifecycle callback (19 callbacks) | 0.1-2.9 us | 0.4-37 us | 0.5-190 us | 0-16 objects (up to 0.55 KB) |
| Whole lifecycle (all 19 callbacks) | 13.8 us | 101 us | 384 us | - |
| Launch hook, caller is an activity | 1.5 us | 2.8 us | 7.0 us | 12 objects, 248 B |
| Launch hook, tracker not initialized | 0.08 us | 0.08 us | 0.5 us | 3 objects, 48 B |
| First frame listener registration (FrameMetrics) | 6.8 us | 53 us | 287 us | - |
| Enqueue to a parked worker (thread wake included) | 38 us | 48 us | 111 us | - |

The slowest callback is `PostStarted`, which registers the first frame listener once per activity; a recording trace session roughly doubles the small callbacks (names are built only then) and stays below 7 us at p50. Run it with:

```
./gradlew :core:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.runBenchmarks=true \
  -Pandroid.testInstrumentationRunnerArguments.class=io.github.santimattius.app.lifecycle.core.MainThreadCostTest
adb logcat -d -s MainThreadCost
```

The results go to logcat (tag `MainThreadCost`) and to `main-thread-cost-trace-<on|off>.txt` in the external files directory of the test app (Gradle uninstalls the app afterwards; use `adb shell am instrument -w -e runBenchmarks true ...` to keep the file). To measure with tracing on, start a trace session for the test package before the run and stop it after, for example `adb shell atrace --async_start -a io.github.santimattius.app.lifecycle.core.test view` ... `adb shell atrace --async_stop -o /dev/null`, and add `-Pandroid.testInstrumentationRunnerArguments.expectTrace=on` so the run fails if the session was not active.

### Limitations

- Launch detection is best effort. Calls that the plugin does not rewrite are not seen: method references to `startActivity`, reflection, `PendingIntent.send` and launches from outside the app. Fragment and legacy overloads are not hooked.
- Caller class and method names in `ActivityLaunchRequested` are baked at build time, before R8. They keep the pre-obfuscation names (retracing with `mapping.txt` is not needed for them, but they may not match names in later stack traces). `ActivityRef.className` is the runtime class name, so it is obfuscated for classes R8 renames; activities declared in the manifest keep their names.
- A launch made from a background thread is reported before it is performed (`callDurationNanos` is -1) and the origin of its transition is `INFERRED` from the lifecycle, not `INSTRUMENTED`.
- `ActivityRef.taskId` is resolved on the background worker, never on the main thread (reading it is a binder call), shortly after the activity is created. It is a snapshot: it is `-1` (unknown) if the activity is already gone by then or the call fails.
- The core device suite has been verified on API 24 and API 28 emulators, including first-frame reporting and trampoline transitions (also previously verified on API 35). API 25-27 have not been tested directly. On API 24-25, the first-frame timestamp marks the beginning of drawing, not frame completion; on API 26-28, it uses the first delivered frame-metrics callback, which can miss earlier frames if callbacks are dropped.
- Foreground continuity is preserved while a linked, newly created activity awaits its first start or a successor. If it never starts, hands off, or is destroyed, background detection remains pending.
- The end of the first-frame tracing slices lags the real frame by roughly 4-20 ms.

## Migration

The legacy `ApplicationLifecycle` and `ApplicationLifecycleObserver` classes, and the `api` dependency on `androidx.lifecycle:lifecycle-process`, were removed from `core`. Foreground and background are now reported as `LifecycleEvent.AppForegrounded` and `LifecycleEvent.AppBackgrounded` through `ActivityTracker` listeners (`ActivityTrackerConfiguration.Builder.addEventListener` or `ActivityTracker.addEventListener`). Unlike `ProcessLifecycleOwner`, these events are not delayed, and a configuration change emits neither. If your app still uses `ProcessLifecycleOwner`, declare `androidx.lifecycle:lifecycle-process` yourself.

## Contributions

If you have improvements or new examples, they are welcome! Open an issue or a pull request with your contribution.

## License

This repository is licensed under the MIT License.

