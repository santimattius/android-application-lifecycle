package io.github.santimattius.app.lifecycle.core;

import fixtures.Recorder;

/** Recording stub of the real hooks class: records "hook:name/argc@class#method" then performs the original call. */
public final class FragmentLaunchHooks {
    public static void startActivity(androidx.fragment.app.Fragment p0, android.content.Intent p1, java.lang.String p2, java.lang.String p3) { Recorder.hook("startActivity/4", p2, p3); p0.startActivity(p1); }
    public static void startActivity(androidx.fragment.app.Fragment p0, android.content.Intent p1, android.os.Bundle p2, java.lang.String p3, java.lang.String p4) { Recorder.hook("startActivity/5", p3, p4); p0.startActivity(p1, p2); }
    public static void startActivityForResult(androidx.fragment.app.Fragment p0, android.content.Intent p1, int p2, java.lang.String p3, java.lang.String p4) { Recorder.hook("startActivityForResult/5", p3, p4); p0.startActivityForResult(p1, p2); }
    public static void startActivityForResult(androidx.fragment.app.Fragment p0, android.content.Intent p1, int p2, android.os.Bundle p3, java.lang.String p4, java.lang.String p5) { Recorder.hook("startActivityForResult/6", p4, p5); p0.startActivityForResult(p1, p2, p3); }
    public static void startIntentSenderForResult(androidx.fragment.app.Fragment p0, android.content.IntentSender p1, int p2, android.content.Intent p3, int p4, int p5, int p6, android.os.Bundle p7, java.lang.String p8, java.lang.String p9) { Recorder.hook("startIntentSenderForResult/10", p8, p9); p0.startIntentSenderForResult(p1, p2, p3, p4, p5, p6, p7); }
}
