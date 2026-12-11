package fixtures;

import android.content.Intent;

/** Framework (android.app) Fragment subclass. */
@SuppressWarnings("deprecation")
public class FrameworkFragmentCaller extends android.app.Fragment {
    public void go(Intent i) { startActivity(i); }

    public void forResult(Intent i, int rc) { startActivityForResult(i, rc); }
}
