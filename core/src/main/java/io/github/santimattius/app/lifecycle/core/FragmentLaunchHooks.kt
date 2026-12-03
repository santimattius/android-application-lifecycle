@file:JvmName("FragmentLaunchHooks")

package io.github.santimattius.app.lifecycle.core

import android.content.Intent
import android.content.IntentSender
import android.os.Bundle
import androidx.fragment.app.Fragment
import io.github.santimattius.app.lifecycle.core.launch.LaunchRuntime

/*
 * Rewriter targets for `androidx.fragment.app.Fragment` receivers. androidx.fragment is a compile
 * only dependency, so this is the only file that refers to it: the rewriter references this class
 * only from apps that have fragments, and apps without them never load it. Same contract as
 * `LaunchHooks`; the caller is the fragment's activity.
 *
 * JVM descriptors (F = Landroidx/fragment/app/Fragment;, S = Ljava/lang/String;; the last two
 * parameters are callerClass, callerMethod):
 *
 *   startActivity(F, Intent, S, S)V
 *   startActivity(F, Intent, Bundle, S, S)V
 *   startActivityForResult(F, Intent, I, S, S)V
 *   startActivityForResult(F, Intent, I, Bundle, S, S)V
 *   startIntentSenderForResult(F, IntentSender, I, Intent, I, I, I, Bundle, S, S)V
 */

internal fun startActivity(fragment: Fragment, intent: Intent, callerClass: String, callerMethod: String) =
    LaunchRuntime.reporter.track(
        callerClass, callerMethod,
        { LaunchRuntime.callerIdOf(fragment.activity) },
        { LaunchRuntime.snapshots(intent) },
    ) { fragment.startActivity(intent) }

internal fun startActivity(
    fragment: Fragment,
    intent: Intent,
    options: Bundle?,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(fragment.activity) },
    { LaunchRuntime.snapshots(intent) },
) { fragment.startActivity(intent, options) }

internal fun startActivityForResult(
    fragment: Fragment,
    intent: Intent,
    requestCode: Int,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(fragment.activity) },
    { LaunchRuntime.snapshots(intent) },
) { @Suppress("DEPRECATION") fragment.startActivityForResult(intent, requestCode) }

internal fun startActivityForResult(
    fragment: Fragment,
    intent: Intent,
    requestCode: Int,
    options: Bundle?,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.reporter.track(
    callerClass, callerMethod,
    { LaunchRuntime.callerIdOf(fragment.activity) },
    { LaunchRuntime.snapshots(intent) },
) { @Suppress("DEPRECATION") fragment.startActivityForResult(intent, requestCode, options) }

internal fun startIntentSenderForResult(
    fragment: Fragment,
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
    @Suppress("DEPRECATION")
    fragment.startIntentSenderForResult(
        intent, requestCode, fillInIntent, flagsMask, flagsValues, extraFlags, options,
    )
}
