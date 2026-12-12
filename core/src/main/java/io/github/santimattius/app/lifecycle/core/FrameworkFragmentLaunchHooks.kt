@file:JvmName("FrameworkFragmentLaunchHooks")

package io.github.santimattius.app.lifecycle.core

import android.content.Intent
import android.content.IntentSender
import android.os.Bundle
import io.github.santimattius.app.lifecycle.core.launch.LaunchRuntime

/*
 * Rewriter targets for framework `android.app.Fragment` receivers (deprecated since API 28, present
 * in every supported API level). Same contract as `LaunchHooks`; the caller is
 * `fragment.getActivity()`, which is null for an unattached fragment (the original call then throws
 * `IllegalStateException`, which propagates and reports nothing).
 *
 * JVM descriptors (F = Landroid/app/Fragment;, S = Ljava/lang/String;; the last two parameters are
 * callerClass, callerMethod):
 *
 *   startActivity(F, Intent, S, S)V
 *   startActivity(F, Intent, Bundle, S, S)V
 *   startActivityForResult(F, Intent, I, S, S)V
 *   startActivityForResult(F, Intent, I, Bundle, S, S)V
 *   startIntentSenderForResult(F, IntentSender, I, Intent, I, I, I, Bundle, S, S)V
 */

@Suppress("DEPRECATION")
internal fun startActivity(fragment: android.app.Fragment, intent: Intent, callerClass: String, callerMethod: String) =
    LaunchRuntime.reporter.track(
        callerClass, callerMethod,
        { LaunchRuntime.callerIdOf(fragment.activity) },
        { LaunchRuntime.snapshots(intent) },
    ) { fragment.startActivity(intent) }

@Suppress("DEPRECATION")
internal fun startActivity(
    fragment: android.app.Fragment,
    intent: Intent,
    options: Bundle?,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(fragment.activity) },
    { LaunchRuntime.snapshots(intent) },
) { fragment.startActivity(intent, options) }

@Suppress("DEPRECATION")
internal fun startActivityForResult(
    fragment: android.app.Fragment,
    intent: Intent,
    requestCode: Int,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(fragment.activity) },
    { LaunchRuntime.snapshots(intent) },
) { fragment.startActivityForResult(intent, requestCode) }

@Suppress("DEPRECATION")
internal fun startActivityForResult(
    fragment: android.app.Fragment,
    intent: Intent,
    requestCode: Int,
    options: Bundle?,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(fragment.activity) },
    { LaunchRuntime.snapshots(intent) },
) { fragment.startActivityForResult(intent, requestCode, options) }

@Suppress("DEPRECATION")
internal fun startIntentSenderForResult(
    fragment: android.app.Fragment,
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
    { LaunchRuntime.callerIdOf(fragment.activity) },
    { LaunchRuntime.senderSnapshots(fillInIntent) },
) {
    fragment.startIntentSenderForResult(
        intent, requestCode, fillInIntent, flagsMask, flagsValues, extraFlags, options,
    )
}
