package com.fixture.app;

import android.app.Activity;
import android.content.Intent;

/** The static receiver type of the call is this Activity subclass, not android.app.Activity. */
public class Launcher extends Activity {
    public void go() {
        startActivity(new Intent());
    }
}
