package io.github.santimattius.app.lifecycle.core;

/**
 * Complete stand-in for the `PendingIntent.send` hooks of :core: one empty public static method per row of the plugin's launch-hooks.txt, because
 * CheckLaunchHooksTask requires every row. One method per line so tests can drop one.
 */
public final class PendingIntentLaunchHooks {
    private PendingIntentLaunchHooks() {}

    public static void send(android.app.PendingIntent p0, int p1, android.app.PendingIntent.OnFinished p2, android.os.Handler p3, java.lang.String p4, java.lang.String p5) { }
    public static void send(android.app.PendingIntent p0, int p1, java.lang.String p2, java.lang.String p3) { }
    public static void send(android.app.PendingIntent p0, android.content.Context p1, int p2, android.content.Intent p3, android.app.PendingIntent.OnFinished p4, android.os.Handler p5, java.lang.String p6, android.os.Bundle p7, java.lang.String p8, java.lang.String p9) { }
    public static void send(android.app.PendingIntent p0, android.content.Context p1, int p2, android.content.Intent p3, android.app.PendingIntent.OnFinished p4, android.os.Handler p5, java.lang.String p6, java.lang.String p7) { }
    public static void send(android.app.PendingIntent p0, android.content.Context p1, int p2, android.content.Intent p3, android.app.PendingIntent.OnFinished p4, android.os.Handler p5, java.lang.String p6, java.lang.String p7, java.lang.String p8) { }
    public static void send(android.app.PendingIntent p0, android.content.Context p1, int p2, android.content.Intent p3, java.lang.String p4, java.lang.String p5) { }
    public static void send(android.app.PendingIntent p0, android.os.Bundle p1, java.lang.String p2, java.lang.String p3) { }
    public static void send(android.app.PendingIntent p0, java.lang.String p1, java.lang.String p2) { }
}
