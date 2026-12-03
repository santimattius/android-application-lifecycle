# Android Application Lifecycle

This repository contains examples of the application lifecycle in Android, including how to identify foreground and background events, as well as strategies to avoid overriding lifecycle methods in `Activity` and `Fragment`.

## Contents

- **Detecting Foreground and Background Events**
- **Using LifecycleOwner and LifecycleObserver** to avoid overriding lifecycle methods
- **Implementations with ProcessLifecycleOwner and Jetpack Lifecycle**

## Example 1: Detect Foreground and Background in an Application

To identify when the application enters the background or foreground, we can use `ProcessLifecycleOwner`:

```kotlin
class AppLifecycleObserver : DefaultLifecycleObserver {
    override fun onStart(owner: LifecycleOwner) {
        Log.d("AppLifecycle", "App in foreground")
    }

    override fun onStop(owner: LifecycleOwner) {
        Log.d("AppLifecycle", "App in background")
    }
}
```

And register it in `Application`:

```kotlin
class MyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        ProcessLifecycleOwner.get().lifecycle.addObserver(AppLifecycleObserver())
    }
}
```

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

### Limitations

- Launch detection is best effort. Calls that the plugin does not rewrite are not seen: method references to `startActivity`, reflection, `PendingIntent.send` and launches from outside the app. Fragment and legacy overloads are not hooked.
- Caller class and method names in `ActivityLaunchRequested` are baked at build time, before R8. They keep the pre-obfuscation names (retracing with `mapping.txt` is not needed for them, but they may not match names in later stack traces). `ActivityRef.className` is the runtime class name, so it is obfuscated for classes R8 renames; activities declared in the manifest keep their names.
- A launch made from a background thread is reported before it is performed (`callDurationNanos` is -1) and the origin of its transition is `INFERRED` from the lifecycle, not `INSTRUMENTED`.
- `ActivityRef.taskId` is currently never populated: it is always `-1` (unknown).
- The code paths for API 24-28 and 24-25 have not been tested on devices or emulators (verified on API 35).
- The end of the first-frame tracing slices lags the real frame by roughly 4-20 ms.

## Contributions

If you have improvements or new examples, they are welcome! Open an issue or a pull request with your contribution.

## License

This repository is licensed under the MIT License.

