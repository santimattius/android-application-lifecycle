package io.github.santimattius.app.lifecycle.core;

import fixtures.Recorder;

/** Recording stub of the real hooks class: records "hook:name/argc@class#method" then performs the original call. */
public final class PendingIntentLaunchHooks {
    public static void send(android.app.PendingIntent p0, java.lang.String p1, java.lang.String p2) throws android.app.PendingIntent.CanceledException { Recorder.hook("send/3", p1, p2); p0.send(); }
    public static void send(android.app.PendingIntent p0, int p1, java.lang.String p2, java.lang.String p3) throws android.app.PendingIntent.CanceledException { Recorder.hook("send/4", p2, p3); p0.send(p1); }
    public static void send(android.app.PendingIntent p0, int p1, android.app.PendingIntent.OnFinished p2, android.os.Handler p3, java.lang.String p4, java.lang.String p5) throws android.app.PendingIntent.CanceledException { Recorder.hook("send/6", p4, p5); p0.send(p1, p2, p3); }
    public static void send(android.app.PendingIntent p0, android.content.Context p1, int p2, android.content.Intent p3, java.lang.String p4, java.lang.String p5) throws android.app.PendingIntent.CanceledException { Recorder.hook("send/6", p4, p5); p0.send(p1, p2, p3); }
    public static void send(android.app.PendingIntent p0, android.content.Context p1, int p2, android.content.Intent p3, android.app.PendingIntent.OnFinished p4, android.os.Handler p5, java.lang.String p6, java.lang.String p7) throws android.app.PendingIntent.CanceledException { Recorder.hook("send/8", p6, p7); p0.send(p1, p2, p3, p4, p5); }
    public static void send(android.app.PendingIntent p0, android.content.Context p1, int p2, android.content.Intent p3, android.app.PendingIntent.OnFinished p4, android.os.Handler p5, java.lang.String p6, java.lang.String p7, java.lang.String p8) throws android.app.PendingIntent.CanceledException { Recorder.hook("send/9", p7, p8); p0.send(p1, p2, p3, p4, p5, p6); }
    public static void send(android.app.PendingIntent p0, android.content.Context p1, int p2, android.content.Intent p3, android.app.PendingIntent.OnFinished p4, android.os.Handler p5, java.lang.String p6, android.os.Bundle p7, java.lang.String p8, java.lang.String p9) throws android.app.PendingIntent.CanceledException { Recorder.hook("send/10", p8, p9); p0.send(p1, p2, p3, p4, p5, p6, p7); }
    public static void send(android.app.PendingIntent p0, android.os.Bundle p1, java.lang.String p2, java.lang.String p3) throws android.app.PendingIntent.CanceledException { Recorder.hook("send/4", p2, p3); p0.send(p1); }
}
