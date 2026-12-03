package android.content;

import android.os.Bundle;
import fixtures.Recorder;

/** Stub: every method records "orig:name/argc" and throws when the intent asks for it. */
public class Context {
    public void startActivity(Intent i) { Recorder.orig("startActivity/1", i); }
    public void startActivity(Intent i, Bundle b) { Recorder.orig("startActivity/2", i); }
    public void startActivity(String unrelated) { Recorder.orig("startActivity(String)", null); }
    public void startActivities(Intent[] is) { Recorder.orig("startActivities/1", null); }
    public void startActivities(Intent[] is, Bundle b) { Recorder.orig("startActivities/2", null); }
    public void startIntentSender(IntentSender s, Intent f, int a, int b, int c) {
        Recorder.orig("startIntentSender/5", f);
    }
    public void startIntentSender(IntentSender s, Intent f, int a, int b, int c, Bundle o) {
        Recorder.orig("startIntentSender/6", f);
    }
}
