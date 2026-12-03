package fixtures;

import android.content.Intent;

/** A static method with a table name and descriptor: INVOKESTATIC is never rewritten. */
public class StaticCaller {
    public static int calls;

    public static void startActivity(Intent i) { calls++; }

    public void go(Intent i) { startActivity(i); }
}
