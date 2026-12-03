package fixtures;

import android.app.Application;
import android.content.Intent;
import android.view.ContextThemeWrapper;

/** Context subtypes that are neither Activity nor ContextWrapper itself. */
public class ThemeCaller {
    public void viaTheme(ContextThemeWrapper c, Intent i) { c.startActivity(i); }

    public void viaApplication(Application a, Intent i) { a.startActivity(i); }
}
