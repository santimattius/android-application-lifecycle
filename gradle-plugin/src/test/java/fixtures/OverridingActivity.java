package fixtures;

import android.app.Activity;
import android.content.Intent;

/** The super call inside the override must stay untouched; the call to the override is rewritten. */
public class OverridingActivity extends Activity {
    @Override
    public void startActivity(Intent i) {
        super.startActivity(i);
    }

    public void go(Intent i) { startActivity(i); }
}
