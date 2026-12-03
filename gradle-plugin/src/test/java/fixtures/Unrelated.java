package fixtures;

import android.content.Intent;

/** Declares its own startActivity(Intent): not a Context, not an Activity, not a Fragment. */
public class Unrelated {
    public static int calls;

    public void startActivity(Intent i) { calls++; }

    public void go(Intent i) { startActivity(i); }
}
