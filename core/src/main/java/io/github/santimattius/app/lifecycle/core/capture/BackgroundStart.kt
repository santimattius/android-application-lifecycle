package io.github.santimattius.app.lifecycle.core.capture

import android.app.ActivityManager

/**
 * Tells whether the process was started to do something other than showing an activity, such as a
 * broadcast or a service.
 *
 * This is a heuristic: it reads the importance of the process when called. The platform does not
 * expose why a process was started. Importance values grow as a process matters less, so
 * everything above `IMPORTANCE_VISIBLE` (foreground services, visible and top processes are at or
 * below it) counts as background work, except `IMPORTANCE_TOP_SLEEPING`, which is 325 since API 28
 * but still means "top app with the screen off".
 */
internal object BackgroundStart {

    fun isBackgroundStart(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        return isBackground(info.importance)
    }

    fun isBackground(importance: Int): Boolean =
        importance > ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE &&
            importance != ActivityManager.RunningAppProcessInfo.IMPORTANCE_TOP_SLEEPING &&
            importance != ActivityManager.RunningAppProcessInfo.IMPORTANCE_TOP_SLEEPING_PRE_28
}
