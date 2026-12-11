package com.fixture.app;

import android.app.Activity;
import android.app.Fragment;
import android.content.Intent;
import android.content.IntentSender;

/** Call sites of the deprecated Activity and framework Fragment launch methods. */
@SuppressWarnings("deprecation")
public class LegacyLaunchers {

    /** Static receiver types are subclasses, as in real code. */
    public static class Host extends Activity {
        public void fromChild(Activity child, Intent i) {
            startActivityFromChild(child, i, 1);
        }

        public void senderFromChild(Activity child, IntentSender s) throws IntentSender.SendIntentException {
            startIntentSenderFromChild(child, s, 1, null, 0, 0, 0);
        }

        public void fromFragment(Fragment f, Intent i) {
            startActivityFromFragment(f, i, 1);
        }
    }

    public static class LegacyFragment extends Fragment {
        public void go(Intent i) {
            startActivity(i);
        }

        public void forResult(Intent i) {
            startActivityForResult(i, 1);
        }

        public void sender(IntentSender s) throws IntentSender.SendIntentException {
            startIntentSenderForResult(s, 1, null, 0, 0, 0, null);
        }
    }
}
