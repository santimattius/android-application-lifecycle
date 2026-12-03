package fixtures;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;

/** Static owner is the receiver class itself (Context) or a supertype-adjacent subclass (ContextWrapper). */
public class ContextCaller {
    public void viaContext(Context c, Intent i) { c.startActivity(i); }

    public void viaWrapper(ContextWrapper c, Intent i) { c.startActivity(i); }

    public void nonMatchingDescriptor(Context c) { c.startActivity("x"); }
}
