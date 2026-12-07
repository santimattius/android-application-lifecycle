package io.github.santimattius.jitpackconsumer;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    public void launch() {
        startActivity(new Intent(this, MainActivity.class));
    }
}
