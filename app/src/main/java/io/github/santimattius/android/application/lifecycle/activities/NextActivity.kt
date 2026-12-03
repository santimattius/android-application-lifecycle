package io.github.santimattius.android.application.lifecycle.activities

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import io.github.santimattius.android.application.lifecycle.composite.CompositeActivity
import io.github.santimattius.android.application.lifecycle.ui.component.LaunchAction
import io.github.santimattius.android.application.lifecycle.ui.component.MainContent
import io.github.santimattius.android.application.lifecycle.ui.theme.AndroidapplicationLifecycleTheme

class NextActivity : CompositeActivity() {

    init {
        addBehaviour(ActivityTracker())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AndroidapplicationLifecycleTheme {
                MainContent(
                    text = "Next Screen",
                    button = "go to back",
                    extraActions = listOf(
                        LaunchAction("(e) relaunch self (singleTop)") {
                            startActivity(Intent(this, NextActivity::class.java))
                        }
                    ),
                ) {
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        }
    }
}
