package fixtures;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Activity subclass: Context hooks through an Activity owner, Activity hooks, a lambda and a constructor call. */
public class ActivityCaller extends Activity {
    public Intent ctorIntent;

    public ActivityCaller() {}

    public ActivityCaller(Intent i) {
        startActivity(i);
    }

    public void go(Intent i) { startActivity(i); }

    public void goWithOptions(Intent i, Bundle b) { startActivity(i, b); }

    public void forResult(Intent i, int rc) { startActivityForResult(i, rc); }

    public boolean ifNeeded(Intent i, int rc) {
        if (startActivityIfNeeded(i, rc)) {
            return true;
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    public void fromChild(Activity child, Intent i, int rc) { startActivityFromChild(child, i, rc); }

    @SuppressWarnings("deprecation")
    public void fromFragment(android.app.Fragment f, Intent i, int rc) { startActivityFromFragment(f, i, rc); }

    public Runnable lambda(Intent i) {
        return () -> startActivity(i);
    }

    /** Branches, a loop, a switch and try/catch around rewritten calls, to prove frames stay valid. */
    public int branchy(Intent[] intents, int mode) {
        int n = 0;
        for (int k = 0; k < intents.length; k++) {
            Intent i = intents[k];
            try {
                switch (mode) {
                    case 0:
                        startActivity(i);
                        break;
                    case 1:
                        startActivityForResult(i, k);
                        break;
                    case 2:
                        if (startNextMatchingActivity(i)) {
                            n += 10;
                        }
                        break;
                    default:
                        n += startActivityIfNeeded(i, k) ? 100 : 1000;
                }
                n++;
            } catch (IllegalStateException e) {
                n += 10000;
            }
        }
        return n;
    }

    /** Only a plain method: has no call to rewrite. */
    public int noCalls(int a) { return a + 1; }
}
