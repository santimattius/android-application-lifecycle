package io.github.santimattius.android.application.lifecycle.activities

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** Draws nothing: starts [NextActivity] and finishes, like a deep link or splash router would. */
class TrampolineActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, NextActivity::class.java))
        finish()
    }
}
