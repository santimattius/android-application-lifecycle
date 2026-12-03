# androidx.fragment is a compile only dependency too: only FragmentLaunchHooks refers to it.
-dontwarn androidx.fragment.**
# FragmentLaunchHooks is the only class that touches androidx.fragment. Like ComponentActivityHooks it
# must stay a class of its own so apps without fragments never load it, and R8 must not merge or
# inline it into LaunchHooks.
-keep,allowobfuscation class io.github.santimattius.app.lifecycle.core.FragmentLaunchHooks {
    *;
}
