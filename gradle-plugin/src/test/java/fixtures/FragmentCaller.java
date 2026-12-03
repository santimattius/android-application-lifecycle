package fixtures;

import android.content.Intent;
import androidx.fragment.app.Fragment;

public class FragmentCaller extends Fragment {
    public void go(Intent i) { startActivity(i); }

    public void forResult(Intent i, int rc) { startActivityForResult(i, rc); }
}
