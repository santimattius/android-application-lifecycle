package android.app;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import fixtures.Recorder;

/** Stub of the framework PendingIntent (a final class, like the real one): records "orig:name/argc". */
public final class PendingIntent {
    public interface OnFinished {}

    public static class CanceledException extends Exception {}

    public void send() throws CanceledException { Recorder.orig("send/0", null); }
    public void send(int code) throws CanceledException { Recorder.orig("send/1", null); }
    public void send(int code, OnFinished f, Handler h) throws CanceledException { Recorder.orig("send/3", null); }
    public void send(Context c, int code, Intent i) throws CanceledException { Recorder.orig("send/3", i); }
    public void send(Context c, int code, Intent i, OnFinished f, Handler h) throws CanceledException { Recorder.orig("send/5", i); }
    public void send(Context c, int code, Intent i, OnFinished f, Handler h, String p) throws CanceledException { Recorder.orig("send/6", i); }
    public void send(Context c, int code, Intent i, OnFinished f, Handler h, String p, Bundle o) throws CanceledException { Recorder.orig("send/7", i); }
    public void send(Bundle o) throws CanceledException { Recorder.orig("send/1", null); }
}
