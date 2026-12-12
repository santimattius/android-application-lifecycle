package android.app;

import android.content.Intent;
import android.content.IntentSender;
import android.os.Bundle;
import fixtures.Recorder;

/** Stub of the framework Fragment: records "orig:name/argc". */
public class Fragment {
    public void startActivity(Intent i) { Recorder.orig("startActivity/1", i); }
    public void startActivity(Intent i, Bundle b) { Recorder.orig("startActivity/2", i); }
    public void startActivityForResult(Intent i, int rc) { Recorder.orig("startActivityForResult/2", i); }
    public void startActivityForResult(Intent i, int rc, Bundle b) { Recorder.orig("startActivityForResult/3", i); }
    public void startIntentSenderForResult(IntentSender s, int rc, Intent f, int a, int b, int c, Bundle o) {
        Recorder.orig("startIntentSenderForResult/7", f);
    }
}
