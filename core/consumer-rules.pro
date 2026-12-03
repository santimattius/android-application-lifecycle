# androidx.activity is a compile only dependency of the library: apps that do not use it must not
# fail the build because of the references from ComponentActivityHooks.
-dontwarn androidx.activity.**

# ComponentActivityHooks is the only class that touches androidx.activity. It must stay a class of
# its own, so it is loaded only when the host app has ComponentActivity. Without this rule R8 may
# inline its method into NewIntentSupport or into the activity callbacks, which every app loads.
-keep,allowobfuscation class io.github.santimattius.app.lifecycle.core.capture.ComponentActivityHooks {
    *;
}

# androidx.fragment is a compile only dependency too: only FragmentLaunchHooks refers to it.
-dontwarn androidx.fragment.**
# FragmentLaunchHooks is the only class that touches androidx.fragment. Like ComponentActivityHooks it
# must stay a class of its own so apps without fragments never load it, and R8 must not merge or
# inline it into LaunchHooks.
-keep,allowobfuscation class io.github.santimattius.app.lifecycle.core.FragmentLaunchHooks {
    *;
}
