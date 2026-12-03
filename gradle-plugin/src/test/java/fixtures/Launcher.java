package fixtures;

import android.content.Intent;

/** An interface declaring a table-shaped method: calls through it are INVOKEINTERFACE. */
public interface Launcher {
    void startActivity(Intent i);
}
