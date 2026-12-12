package com.fixture.app;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/** Call sites of PendingIntent.send; only the API 31+ activity ones are reported, the rewrite is unconditional. */
public class PendingIntentLaunchers {

    public void plain(PendingIntent p) throws PendingIntent.CanceledException {
        p.send();
    }

    public void withContext(PendingIntent p, Context c, Intent fillIn) throws PendingIntent.CanceledException {
        p.send(c, 0, fillIn);
    }

    public void withOptions(PendingIntent p, Context c, Intent fillIn, Bundle options) throws PendingIntent.CanceledException {
        p.send(c, 0, fillIn, null, null, null, options);
    }
}
