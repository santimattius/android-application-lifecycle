package io.github.santimattius.app.lifecycle.core;

/**
 * Complete stand-in for the `LaunchHooks` of :core: one empty public static method per row of the plugin's launch-hooks.txt, because
 * CheckLaunchHooksTask requires every row. One method per line so tests can drop one.
 */
public final class LaunchHooks {
    private LaunchHooks() {}

    public static void startActivities(android.content.Context p0, android.content.Intent[] p1, android.os.Bundle p2, java.lang.String p3, java.lang.String p4) { }
    public static void startActivities(android.content.Context p0, android.content.Intent[] p1, java.lang.String p2, java.lang.String p3) { }
    public static void startActivity(android.content.Context p0, android.content.Intent p1, android.os.Bundle p2, java.lang.String p3, java.lang.String p4) { }
    public static void startActivity(android.content.Context p0, android.content.Intent p1, java.lang.String p2, java.lang.String p3) { }
    public static void startActivityForResult(android.app.Activity p0, android.content.Intent p1, int p2, android.os.Bundle p3, java.lang.String p4, java.lang.String p5) { }
    public static void startActivityForResult(android.app.Activity p0, android.content.Intent p1, int p2, java.lang.String p3, java.lang.String p4) { }
    public static void startActivityFromChild(android.app.Activity p0, android.app.Activity p1, android.content.Intent p2, int p3, android.os.Bundle p4, java.lang.String p5, java.lang.String p6) { }
    public static void startActivityFromChild(android.app.Activity p0, android.app.Activity p1, android.content.Intent p2, int p3, java.lang.String p4, java.lang.String p5) { }
    public static void startActivityFromFragment(android.app.Activity p0, android.app.Fragment p1, android.content.Intent p2, int p3, android.os.Bundle p4, java.lang.String p5, java.lang.String p6) { }
    public static void startActivityFromFragment(android.app.Activity p0, android.app.Fragment p1, android.content.Intent p2, int p3, java.lang.String p4, java.lang.String p5) { }
    public static boolean startActivityIfNeeded(android.app.Activity p0, android.content.Intent p1, int p2, android.os.Bundle p3, java.lang.String p4, java.lang.String p5) { return false; }
    public static boolean startActivityIfNeeded(android.app.Activity p0, android.content.Intent p1, int p2, java.lang.String p3, java.lang.String p4) { return false; }
    public static void startIntentSender(android.content.Context p0, android.content.IntentSender p1, android.content.Intent p2, int p3, int p4, int p5, android.os.Bundle p6, java.lang.String p7, java.lang.String p8) { }
    public static void startIntentSender(android.content.Context p0, android.content.IntentSender p1, android.content.Intent p2, int p3, int p4, int p5, java.lang.String p6, java.lang.String p7) { }
    public static void startIntentSenderForResult(android.app.Activity p0, android.content.IntentSender p1, int p2, android.content.Intent p3, int p4, int p5, int p6, android.os.Bundle p7, java.lang.String p8, java.lang.String p9) { }
    public static void startIntentSenderForResult(android.app.Activity p0, android.content.IntentSender p1, int p2, android.content.Intent p3, int p4, int p5, int p6, java.lang.String p7, java.lang.String p8) { }
    public static void startIntentSenderFromChild(android.app.Activity p0, android.app.Activity p1, android.content.IntentSender p2, int p3, android.content.Intent p4, int p5, int p6, int p7, android.os.Bundle p8, java.lang.String p9, java.lang.String p10) { }
    public static void startIntentSenderFromChild(android.app.Activity p0, android.app.Activity p1, android.content.IntentSender p2, int p3, android.content.Intent p4, int p5, int p6, int p7, java.lang.String p8, java.lang.String p9) { }
    public static boolean startNextMatchingActivity(android.app.Activity p0, android.content.Intent p1, android.os.Bundle p2, java.lang.String p3, java.lang.String p4) { return false; }
    public static boolean startNextMatchingActivity(android.app.Activity p0, android.content.Intent p1, java.lang.String p2, java.lang.String p3) { return false; }
}
