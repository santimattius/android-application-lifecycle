package io.github.santimattius.app.lifecycle.core;

import fixtures.Recorder;

/** Recording stub of the real hooks class: records "hook:name/argc@class#method" then performs the original call. */
public final class LaunchHooks {
    public static void startActivity(android.content.Context p0, android.content.Intent p1, java.lang.String p2, java.lang.String p3) { Recorder.hook("startActivity/4", p2, p3); p0.startActivity(p1); }
    public static void startActivity(android.content.Context p0, android.content.Intent p1, android.os.Bundle p2, java.lang.String p3, java.lang.String p4) { Recorder.hook("startActivity/5", p3, p4); p0.startActivity(p1, p2); }
    public static void startActivities(android.content.Context p0, android.content.Intent[] p1, java.lang.String p2, java.lang.String p3) { Recorder.hook("startActivities/4", p2, p3); p0.startActivities(p1); }
    public static void startActivities(android.content.Context p0, android.content.Intent[] p1, android.os.Bundle p2, java.lang.String p3, java.lang.String p4) { Recorder.hook("startActivities/5", p3, p4); p0.startActivities(p1, p2); }
    public static void startIntentSender(android.content.Context p0, android.content.IntentSender p1, android.content.Intent p2, int p3, int p4, int p5, java.lang.String p6, java.lang.String p7) { Recorder.hook("startIntentSender/8", p6, p7); p0.startIntentSender(p1, p2, p3, p4, p5); }
    public static void startIntentSender(android.content.Context p0, android.content.IntentSender p1, android.content.Intent p2, int p3, int p4, int p5, android.os.Bundle p6, java.lang.String p7, java.lang.String p8) { Recorder.hook("startIntentSender/9", p7, p8); p0.startIntentSender(p1, p2, p3, p4, p5, p6); }
    public static void startActivityForResult(android.app.Activity p0, android.content.Intent p1, int p2, java.lang.String p3, java.lang.String p4) { Recorder.hook("startActivityForResult/5", p3, p4); p0.startActivityForResult(p1, p2); }
    public static void startActivityForResult(android.app.Activity p0, android.content.Intent p1, int p2, android.os.Bundle p3, java.lang.String p4, java.lang.String p5) { Recorder.hook("startActivityForResult/6", p4, p5); p0.startActivityForResult(p1, p2, p3); }
    public static boolean startActivityIfNeeded(android.app.Activity p0, android.content.Intent p1, int p2, java.lang.String p3, java.lang.String p4) { Recorder.hook("startActivityIfNeeded/5", p3, p4); return p0.startActivityIfNeeded(p1, p2); }
    public static boolean startActivityIfNeeded(android.app.Activity p0, android.content.Intent p1, int p2, android.os.Bundle p3, java.lang.String p4, java.lang.String p5) { Recorder.hook("startActivityIfNeeded/6", p4, p5); return p0.startActivityIfNeeded(p1, p2, p3); }
    public static boolean startNextMatchingActivity(android.app.Activity p0, android.content.Intent p1, java.lang.String p2, java.lang.String p3) { Recorder.hook("startNextMatchingActivity/4", p2, p3); return p0.startNextMatchingActivity(p1); }
    public static boolean startNextMatchingActivity(android.app.Activity p0, android.content.Intent p1, android.os.Bundle p2, java.lang.String p3, java.lang.String p4) { Recorder.hook("startNextMatchingActivity/5", p3, p4); return p0.startNextMatchingActivity(p1, p2); }
    public static void startIntentSenderForResult(android.app.Activity p0, android.content.IntentSender p1, int p2, android.content.Intent p3, int p4, int p5, int p6, java.lang.String p7, java.lang.String p8) { Recorder.hook("startIntentSenderForResult/9", p7, p8); p0.startIntentSenderForResult(p1, p2, p3, p4, p5, p6); }
    public static void startIntentSenderForResult(android.app.Activity p0, android.content.IntentSender p1, int p2, android.content.Intent p3, int p4, int p5, int p6, android.os.Bundle p7, java.lang.String p8, java.lang.String p9) { Recorder.hook("startIntentSenderForResult/10", p8, p9); p0.startIntentSenderForResult(p1, p2, p3, p4, p5, p6, p7); }
}
