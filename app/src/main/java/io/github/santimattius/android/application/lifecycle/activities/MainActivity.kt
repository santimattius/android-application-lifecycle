package io.github.santimattius.android.application.lifecycle.activities

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlin.concurrent.thread
import io.github.santimattius.android.application.lifecycle.MyAppLifecycleObserver
import io.github.santimattius.android.application.lifecycle.callbacks.MyActivityLifecycleCallbacks
import io.github.santimattius.android.application.lifecycle.composite.CompositeActivity
import io.github.santimattius.android.application.lifecycle.recommendations.MyViewModel
import io.github.santimattius.android.application.lifecycle.ui.component.LaunchAction
import io.github.santimattius.android.application.lifecycle.ui.component.MainContent
import io.github.santimattius.android.application.lifecycle.ui.theme.AndroidapplicationLifecycleTheme

class MainActivity : CompositeActivity() {

    private val lifecycleCallbacks = MyActivityLifecycleCallbacks()
    private val myAppLifecycleObserver = MyAppLifecycleObserver()
    private val viewModel by viewModels<MyViewModel> { viewModelFactory { initializer { MyViewModel() } } }

    init {
        addBehaviour(ActivityTracker())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            registerActivityLifecycleCallbacks(lifecycleCallbacks)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(myAppLifecycleObserver)
        viewModel.state.observe(this){ state ->
            Log.d(this::class.simpleName, "onCreate: $state")
        }
        setContent {
            AndroidapplicationLifecycleTheme {
                MainContent(
                    text = "Main Screen",
                    button = "(a) startActivity on main thread",
                    extraActions = launchActions(),
                ) {
                    val intent = Intent(this, NextActivity::class.java)
                    startActivity(intent)
                }
            }
        }
    }

    private fun launchActions() = listOf(
        LaunchAction("(b) startActivityForResult") {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(this, NextActivity::class.java), REQUEST_NEXT)
        },
        LaunchAction("(c) background thread + app context") {
            val appContext = applicationContext
            thread(name = "demo-launcher") {
                val intent = Intent(appContext, NextActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(intent)
            }
        },
        LaunchAction("(d) via trampoline activity") {
            startActivity(Intent(this, TrampolineActivity::class.java))
        },
    )

    override fun onDestroy() {
        super.onDestroy()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            unregisterActivityLifecycleCallbacks(lifecycleCallbacks)
        }
    }

    private companion object {
        const val REQUEST_NEXT = 1
    }
}
