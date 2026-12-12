package fixtures;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

public class PendingIntentCaller {
    public void viaFillIn(PendingIntent p, Context c, Intent i) throws PendingIntent.CanceledException { p.send(c, 0, i); }

    public void viaNoArgs(PendingIntent p) throws PendingIntent.CanceledException { p.send(); }
}
