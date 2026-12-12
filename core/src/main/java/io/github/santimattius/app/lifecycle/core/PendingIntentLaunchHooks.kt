@file:JvmName("PendingIntentLaunchHooks")

package io.github.santimattius.app.lifecycle.core

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import androidx.annotation.RequiresApi
import io.github.santimattius.app.lifecycle.core.launch.LaunchRuntime

/*
 * Rewriter targets for `android.app.PendingIntent.send` call sites (`PendingIntent` is a final
 * class, so only calls whose static receiver type is `PendingIntent` match). Same call-site shape as
 * `LaunchHooks`: `[pendingIntent, args..., callerClass, callerMethod]` + `invokestatic`.
 *
 * Reporting policy (user decision): a send is reported only when `Build.VERSION.SDK_INT >= 31` and
 * `pendingIntent.isActivity()` (API 31). Otherwise the original method is called directly, without
 * tracking, so on API 24-30 and for broadcast/service/foreground-service pending intents nothing is
 * reported and the only overhead is the check. Reported sends are described by the fill-in intent
 * (an empty snapshot when null or absent; the destination of the pending intent is opaque), and the
 * caller is the `Context` argument's activity when the overload has one, else unknown.
 *
 * Accepted limits: `send` returns before the activity starts, so the measured call duration says
 * little; a background activity launch blocked by the system (API 29+, stricter on 34+) is still
 * reported as a launch and is not retracted, because `send` does not throw for it.
 * `CanceledException` propagates unchanged and then nothing is reported (retracted off the main thread).
 * The `isActivity` API 31 reference lives in an isolated holder, never touched below API 31.
 *
 * JVM descriptors (P = Landroid/app/PendingIntent;, F = Landroid/app/PendingIntent$OnFinished;,
 * H = Landroid/os/Handler;; the last two parameters are callerClass, callerMethod):
 *
 *   send(P, S, S)V
 *   send(P, I, S, S)V
 *   send(P, I, F, H, S, S)V
 *   send(P, Context, I, Intent, S, S)V
 *   send(P, Context, I, Intent, F, H, S, S)V
 *   send(P, Context, I, Intent, F, H, String, S, S)V
 *   send(P, Context, I, Intent, F, H, String, Bundle, S, S)V
 *   send(P, Bundle, S, S)V
 */

/** Isolates the API 31 `isActivity` reference from callers that run on older platforms. */
@RequiresApi(Build.VERSION_CODES.S)
private object PendingIntentApi31 {
    fun isActivity(pendingIntent: PendingIntent): Boolean = pendingIntent.isActivity
}

@SuppressLint("NewApi") // only reached through `LaunchRuntime.trackIfActivityPendingIntent`, which checks sdkInt first
private fun isActivity(pendingIntent: PendingIntent): Boolean = PendingIntentApi31.isActivity(pendingIntent)

internal fun send(pendingIntent: PendingIntent, callerClass: String, callerMethod: String) =
    LaunchRuntime.trackIfActivityPendingIntent(
        LaunchRuntime.reporter, Build.VERSION.SDK_INT, { isActivity(pendingIntent) },
        callerClass, callerMethod, { null }, { LaunchRuntime.senderSnapshots(null) },
    ) { pendingIntent.send() }

internal fun send(pendingIntent: PendingIntent, code: Int, callerClass: String, callerMethod: String) =
    LaunchRuntime.trackIfActivityPendingIntent(
        LaunchRuntime.reporter, Build.VERSION.SDK_INT, { isActivity(pendingIntent) },
        callerClass, callerMethod, { null }, { LaunchRuntime.senderSnapshots(null) },
    ) { pendingIntent.send(code) }

internal fun send(
    pendingIntent: PendingIntent,
    code: Int,
    onFinished: PendingIntent.OnFinished?,
    handler: Handler?,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.trackIfActivityPendingIntent(
    LaunchRuntime.reporter, Build.VERSION.SDK_INT, { isActivity(pendingIntent) },
    callerClass, callerMethod, { null }, { LaunchRuntime.senderSnapshots(null) },
) { pendingIntent.send(code, onFinished, handler) }

internal fun send(
    pendingIntent: PendingIntent,
    context: Context?,
    code: Int,
    intent: Intent?,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.trackIfActivityPendingIntent(
    LaunchRuntime.reporter, Build.VERSION.SDK_INT, { isActivity(pendingIntent) },
    callerClass, callerMethod, { LaunchRuntime.callerIdOf(context) }, { LaunchRuntime.senderSnapshots(intent) },
) { pendingIntent.send(context, code, intent) }

internal fun send(
    pendingIntent: PendingIntent,
    context: Context?,
    code: Int,
    intent: Intent?,
    onFinished: PendingIntent.OnFinished?,
    handler: Handler?,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.trackIfActivityPendingIntent(
    LaunchRuntime.reporter, Build.VERSION.SDK_INT, { isActivity(pendingIntent) },
    callerClass, callerMethod, { LaunchRuntime.callerIdOf(context) }, { LaunchRuntime.senderSnapshots(intent) },
) { pendingIntent.send(context, code, intent, onFinished, handler) }

internal fun send(
    pendingIntent: PendingIntent,
    context: Context?,
    code: Int,
    intent: Intent?,
    onFinished: PendingIntent.OnFinished?,
    handler: Handler?,
    requiredPermission: String?,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.trackIfActivityPendingIntent(
    LaunchRuntime.reporter, Build.VERSION.SDK_INT, { isActivity(pendingIntent) },
    callerClass, callerMethod, { LaunchRuntime.callerIdOf(context) }, { LaunchRuntime.senderSnapshots(intent) },
) { pendingIntent.send(context, code, intent, onFinished, handler, requiredPermission) }

internal fun send(
    pendingIntent: PendingIntent,
    context: Context?,
    code: Int,
    intent: Intent?,
    onFinished: PendingIntent.OnFinished?,
    handler: Handler?,
    requiredPermission: String?,
    options: Bundle?,
    callerClass: String,
    callerMethod: String,
) = LaunchRuntime.trackIfActivityPendingIntent(
    LaunchRuntime.reporter, Build.VERSION.SDK_INT, { isActivity(pendingIntent) },
    callerClass, callerMethod, { LaunchRuntime.callerIdOf(context) }, { LaunchRuntime.senderSnapshots(intent) },
) { pendingIntent.send(context, code, intent, onFinished, handler, requiredPermission, options) }

internal fun send(pendingIntent: PendingIntent, options: Bundle?, callerClass: String, callerMethod: String) =
    LaunchRuntime.trackIfActivityPendingIntent(
        LaunchRuntime.reporter, Build.VERSION.SDK_INT, { isActivity(pendingIntent) },
        callerClass, callerMethod, { null }, { LaunchRuntime.senderSnapshots(null) },
    ) { pendingIntent.send(options) }
