package fixtures;

import android.content.Intent;
import java.util.ArrayList;
import java.util.List;

/** Shared event log of the stubs. Tests clear it before each scenario. */
public final class Recorder {
    public static final List<String> events = new ArrayList<>();

    private Recorder() {}

    public static void orig(String label, Intent intent) {
        events.add("orig:" + label);
        if (intent != null && intent.fail) throw new IllegalStateException("boom");
    }

    public static void hook(String label, String callerClass, String callerMethod) {
        events.add("hook:" + label + "@" + callerClass + "#" + callerMethod);
    }
}
