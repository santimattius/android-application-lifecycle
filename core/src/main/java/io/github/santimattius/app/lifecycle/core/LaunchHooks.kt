@file:JvmName("LaunchHooks")

package io.github.santimattius.app.lifecycle.core

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Bundle
import io.github.santimattius.app.lifecycle.core.launch.LaunchRuntime

/*
 * Targets of the bytecode rewriter for `Context` and `Activity` start activity calls. They are
 * `internal` top level functions, which Kotlin compiles to `public static` and unmangled methods of
 * the class `io.github.santimattius.app.lifecycle.core.LaunchHooks`; the contract test pins that.
 * They are not part of the public Kotlin API.
 *
 * A call site `[receiver, args...]` becomes `[receiver, args..., callerClass, callerMethod]`
 * followed by `invokestatic`. Each hook performs the original call exactly once and returns exactly
 * what it returns; exceptions propagate unchanged. A call that throws, or a `Boolean` hook that
 * returns false, reports nothing. On the main thread the launch is reported after the call; off
 * the main thread it is reported before it and retracted if nothing started (see
 * `LaunchReporter`). Only the outermost hook call of a thread reports.
 *
 * Accepted limits: Kotlin's non-null parameter assertions throw a hook-originated NPE for null
 * arguments. Off-main callers have no caller instance id. Each hook allocates a few small objects
 * per call on the calling thread. `IntentSender` launches are described by their fill in intent (an
 * empty snapshot when null), since the sender's own intent is opaque. The deprecated
 * `startActivityFromChild`, `startIntentSenderFromChild` and `startActivityFromFragment` are hooked
 * with the host `Activity` (the method's receiver) as the caller; the framework `android.app.Fragment`
 * is handled by `FrameworkFragmentLaunchHooks`.
 *
 * JVM descriptors (S = Ljava/lang/String;, the last two parameters are callerClass, callerMethod):
 *
 *   Context receiver (Landroid/content/Context;, also valid for subtypes):
 *   startActivity(Context, Intent, S, S)V
 *   startActivity(Context, Intent, Bundle, S, S)V
 *   startActivities(Context, Intent[], S, S)V
 *   startActivities(Context, Intent[], Bundle, S, S)V
 *   startIntentSender(Context, IntentSender, Intent, I, I, I, S, S)V
 *   startIntentSender(Context, IntentSender, Intent, I, I, I, Bundle, S, S)V
 *
 *   Activity receiver (Landroid/app/Activity;):
 *   startActivityForResult(Activity, Intent, I, S, S)V
 *   startActivityForResult(Activity, Intent, I, Bundle, S, S)V
 *   startActivityIfNeeded(Activity, Intent, I, S, S)Z
 *   startActivityIfNeeded(Activity, Intent, I, Bundle, S, S)Z
 *   startNextMatchingActivity(Activity, Intent, S, S)Z
 *   startNextMatchingActivity(Activity, Intent, Bundle, S, S)Z
 *   startIntentSenderForResult(Activity, IntentSender, I, Intent, I, I, I, S, S)V
 *   startIntentSenderForResult(Activity, IntentSender, I, Intent, I, I, I, Bundle, S, S)V
 *   startActivityFromChild(Activity, Activity, Intent, I, S, S)V
 *   startActivityFromChild(Activity, Activity, Intent, I, Bundle, S, S)V
 *   startIntentSenderFromChild(Activity, Activity, IntentSender, I, Intent, I, I, I, S, S)V
 *   startIntentSenderFromChild(Activity, Activity, IntentSender, I, Intent, I, I, I, Bundle, S, S)V
 *   startActivityFromFragment(Activity, android.app.Fragment, Intent, I, S, S)V
 *   startActivityFromFragment(Activity, android.app.Fragment, Intent, I, Bundle, S, S)V
 *
 * Types are written by simple name here; the exact descriptors are in `LaunchHookContract` (tests).
 * Fragment receivers are handled by `FragmentLaunchHooks` (androidx) and `FrameworkFragmentLaunchHooks`
 * (`android.app.Fragment`).
 */

// region Context

internal fun startActivity(context: Context, intent: Intent, callerClass: String, callerMethod: String) =
    LaunchRuntime.reporter.track(
        callerClass, callerMethod,
        { LaunchRuntime.callerIdOf(context) },
        { LaunchRuntime.snapshots(intent) },
    ) { context.startActivity(intent) }

internal fun startActivity(
    context: Context,
    intent: Intent,
    options: Bundle?,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(context) },
    { LaunchRuntime.snapshots(intent) },
) { context.startActivity(intent, options) }

internal fun startActivities(
    context: Context,
    intents: Array<Intent>,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(context) },
    { LaunchRuntime.snapshots(intents) },
) { context.startActivities(intents) }

internal fun startActivities(
    context: Context,
    intents: Array<Intent>,
    options: Bundle?,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(context) },
    { LaunchRuntime.snapshots(intents) },
) { context.startActivities(intents, options) }

internal fun startIntentSender(
    context: Context,
    intent: IntentSender,
    fillInIntent: Intent?,
    flagsMask: Int,
    flagsValues: Int,
    extraFlags: Int,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(context) },
    { LaunchRuntime.senderSnapshots(fillInIntent) },
) { context.startIntentSender(intent, fillInIntent, flagsMask, flagsValues, extraFlags) }

internal fun startIntentSender(
    context: Context,
    intent: IntentSender,
    fillInIntent: Intent?,
    flagsMask: Int,
    flagsValues: Int,
    extraFlags: Int,
    options: Bundle?,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(context) },
    { LaunchRuntime.senderSnapshots(fillInIntent) },
) { context.startIntentSender(intent, fillInIntent, flagsMask, flagsValues, extraFlags, options) }

// endregion

// region Activity

internal fun startActivityForResult(
    activity: Activity,
    intent: Intent,
    requestCode: Int,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(activity) },
    { LaunchRuntime.snapshots(intent) },
) { activity.startActivityForResult(intent, requestCode) }

internal fun startActivityForResult(
    activity: Activity,
    intent: Intent,
    requestCode: Int,
    options: Bundle?,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(activity) },
    { LaunchRuntime.snapshots(intent) },
) { activity.startActivityForResult(intent, requestCode, options) }

internal fun startActivityIfNeeded(
    activity: Activity,
    intent: Intent,
    requestCode: Int,
    callerClass: String,
    callerMethod: String,
): Boolean = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(activity) },
    { LaunchRuntime.snapshots(intent) },
    { it },
) { activity.startActivityIfNeeded(intent, requestCode) }

internal fun startActivityIfNeeded(
    activity: Activity,
    intent: Intent,
    requestCode: Int,
    options: Bundle?,
    callerClass: String,
    callerMethod: String,
): Boolean = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(activity) },
    { LaunchRuntime.snapshots(intent) },
    { it },
) { activity.startActivityIfNeeded(intent, requestCode, options) }

internal fun startNextMatchingActivity(
    activity: Activity,
    intent: Intent,
    callerClass: String,
    callerMethod: String,
): Boolean = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(activity) },
    { LaunchRuntime.snapshots(intent) },
    { it },
) { activity.startNextMatchingActivity(intent) }

internal fun startNextMatchingActivity(
    activity: Activity,
    intent: Intent,
    options: Bundle?,
    callerClass: String,
    callerMethod: String,
): Boolean = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(activity) },
    { LaunchRuntime.snapshots(intent) },
    { it },
) { activity.startNextMatchingActivity(intent, options) }

internal fun startIntentSenderForResult(
    activity: Activity,
    intent: IntentSender,
    requestCode: Int,
    fillInIntent: Intent?,
    flagsMask: Int,
    flagsValues: Int,
    extraFlags: Int,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(activity) },
    { LaunchRuntime.senderSnapshots(fillInIntent) },
) { activity.startIntentSenderForResult(intent, requestCode, fillInIntent, flagsMask, flagsValues, extraFlags) }

internal fun startIntentSenderForResult(
    activity: Activity,
    intent: IntentSender,
    requestCode: Int,
    fillInIntent: Intent?,
    flagsMask: Int,
    flagsValues: Int,
    extraFlags: Int,
    options: Bundle?,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(activity) },
    { LaunchRuntime.senderSnapshots(fillInIntent) },
) {
    activity.startIntentSenderForResult(
        intent, requestCode, fillInIntent, flagsMask, flagsValues, extraFlags, options,
    )
}

// endregion

// region Deprecated Activity launch methods

@Suppress("DEPRECATION")
internal fun startActivityFromChild(
    activity: Activity,
    child: Activity,
    intent: Intent,
    requestCode: Int,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(activity) },
    { LaunchRuntime.snapshots(intent) },
) { activity.startActivityFromChild(child, intent, requestCode) }

@Suppress("DEPRECATION")
internal fun startActivityFromChild(
    activity: Activity,
    child: Activity,
    intent: Intent,
    requestCode: Int,
    options: Bundle?,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(activity) },
    { LaunchRuntime.snapshots(intent) },
) { activity.startActivityFromChild(child, intent, requestCode, options) }

@Suppress("DEPRECATION")
internal fun startIntentSenderFromChild(
    activity: Activity,
    child: Activity,
    intent: IntentSender,
    requestCode: Int,
    fillInIntent: Intent?,
    flagsMask: Int,
    flagsValues: Int,
    extraFlags: Int,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(activity) },
    { LaunchRuntime.senderSnapshots(fillInIntent) },
) {
    activity.startIntentSenderFromChild(child, intent, requestCode, fillInIntent, flagsMask, flagsValues, extraFlags)
}

@Suppress("DEPRECATION")
internal fun startIntentSenderFromChild(
    activity: Activity,
    child: Activity,
    intent: IntentSender,
    requestCode: Int,
    fillInIntent: Intent?,
    flagsMask: Int,
    flagsValues: Int,
    extraFlags: Int,
    options: Bundle?,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(activity) },
    { LaunchRuntime.senderSnapshots(fillInIntent) },
) {
    activity.startIntentSenderFromChild(
        child, intent, requestCode, fillInIntent, flagsMask, flagsValues, extraFlags, options,
    )
}

@Suppress("DEPRECATION")
internal fun startActivityFromFragment(
    activity: Activity,
    fragment: android.app.Fragment,
    intent: Intent,
    requestCode: Int,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(activity) },
    { LaunchRuntime.snapshots(intent) },
) { activity.startActivityFromFragment(fragment, intent, requestCode) }

@Suppress("DEPRECATION")
internal fun startActivityFromFragment(
    activity: Activity,
    fragment: android.app.Fragment,
    intent: Intent,
    requestCode: Int,
    options: Bundle?,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(activity) },
    { LaunchRuntime.snapshots(intent) },
) { activity.startActivityFromFragment(fragment, intent, requestCode, options) }

// endregion
