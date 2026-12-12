package io.github.santimattius.app.lifecycle.core;

/**
 * Complete stand-in for the androidx Fragment hooks of :core: one empty public static method per row of the plugin's launch-hooks.txt, because
 * CheckLaunchHooksTask requires every row. One method per line so tests can drop one.
 */
public final class FragmentLaunchHooks {
    private FragmentLaunchHooks() {}

    public static void startActivity(androidx.fragment.app.Fragment p0, android.content.Intent p1, android.os.Bundle p2, java.lang.String p3, java.lang.String p4) { }
    public static void startActivity(androidx.fragment.app.Fragment p0, android.content.Intent p1, java.lang.String p2, java.lang.String p3) { }
    public static void startActivityForResult(androidx.fragment.app.Fragment p0, android.content.Intent p1, int p2, android.os.Bundle p3, java.lang.String p4, java.lang.String p5) { }
    public static void startActivityForResult(androidx.fragment.app.Fragment p0, android.content.Intent p1, int p2, java.lang.String p3, java.lang.String p4) { }
    public static void startIntentSenderForResult(androidx.fragment.app.Fragment p0, android.content.IntentSender p1, int p2, android.content.Intent p3, int p4, int p5, int p6, android.os.Bundle p7, java.lang.String p8, java.lang.String p9) { }
}
