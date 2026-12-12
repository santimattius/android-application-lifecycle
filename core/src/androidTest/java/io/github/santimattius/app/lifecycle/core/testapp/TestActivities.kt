package io.github.santimattius.app.lifecycle.core.testapp

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import androidx.activity.ComponentActivity
import java.util.concurrent.CopyOnWriteArrayList

/** Draws something so the window produces a first frame, and can be finished from the tests. */
open class TestActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        live.add(this)
        setContentView(TextView(this).apply { text = javaClass.simpleName })
    }

    override fun onDestroy() {
        live.remove(this)
        super.onDestroy()
    }

    companion object {
        /** Only the main thread adds or removes; tests read it from the instrumentation thread. */
        private val live = CopyOnWriteArrayList<TestActivity>()

        /** The most recently created live instance. */
        fun current(): TestActivity? = live.lastOrNull()

        fun finishAll() {
            live.forEach { it.runOnUiThread(it::finish) }
        }
    }
}

class ActivityA : TestActivity()

class ActivityB : TestActivity()

class SingleTopActivity : TestActivity()

/** Starts [ActivityB] and finishes without ever drawing. */
class TrampolineActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, ActivityB::class.java))
        finish()
    }
}

/** Hosts androidx fragments for the Fragment launch hook tests. */
class FragmentHostActivity : androidx.fragment.app.FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply { text = javaClass.simpleName })
    }
}

/** Deprecated [android.app.ActivityGroup] host for the `startActivityFromChild` hook tests. */
@Suppress("DEPRECATION")
class GroupHostActivity : android.app.ActivityGroup() {

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply { text = javaClass.simpleName })
    }
}

/** Hosts framework (`android.app`) fragments for the framework Fragment launch hook tests. */
class FrameworkFragmentHostActivity : android.app.Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply { text = javaClass.simpleName })
    }
}
