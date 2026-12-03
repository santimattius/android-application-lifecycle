package android.app;

import android.content.ContextWrapper;
import android.content.Intent;
import android.content.IntentSender;
import android.os.Bundle;
import fixtures.Recorder;

/** Stub: records "orig:name/argc"; boolean variants return {@code intent.result}. */
public class Activity extends ContextWrapper {
    public void startActivityForResult(Intent i, int rc) { Recorder.orig("startActivityForResult/2", i); }
    public void startActivityForResult(Intent i, int rc, Bundle b) { Recorder.orig("startActivityForResult/3", i); }
    public boolean startActivityIfNeeded(Intent i, int rc) {
        Recorder.orig("startActivityIfNeeded/2", i);
        return i.result;
    }
    public boolean startActivityIfNeeded(Intent i, int rc, Bundle b) {
        Recorder.orig("startActivityIfNeeded/3", i);
        return i.result;
    }
    public boolean startNextMatchingActivity(Intent i) {
        Recorder.orig("startNextMatchingActivity/1", i);
        return i.result;
    }
    public boolean startNextMatchingActivity(Intent i, Bundle b) {
        Recorder.orig("startNextMatchingActivity/2", i);
        return i.result;
    }
    public void startIntentSenderForResult(IntentSender s, int rc, Intent f, int a, int b, int c) {
        Recorder.orig("startIntentSenderForResult/6", f);
    }
    public void startIntentSenderForResult(IntentSender s, int rc, Intent f, int a, int b, int c, Bundle o) {
        Recorder.orig("startIntentSenderForResult/7", f);
    }
}
