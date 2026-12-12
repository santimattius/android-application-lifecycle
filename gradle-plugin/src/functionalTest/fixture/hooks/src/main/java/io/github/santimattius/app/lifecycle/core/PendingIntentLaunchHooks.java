package io.github.santimattius.app.lifecycle.core;

/** Marker stand-in for the `PendingIntent.send` hooks of :core; D8 does not link-check call targets. */
public final class PendingIntentLaunchHooks {
    private PendingIntentLaunchHooks() {}
}
