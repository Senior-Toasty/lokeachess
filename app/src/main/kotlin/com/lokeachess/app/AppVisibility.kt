package com.lokeachess.app

import android.app.Activity
import android.app.Application
import android.os.Bundle

/**
 * Tracks whether any Lokeachess activity is visible. Android only lets a visible app start
 * the package installer's confirmation screen, so installs and confirmations consult this
 * instead of starting an activity from the background.
 */
object AppVisibility : Application.ActivityLifecycleCallbacks {
    @Volatile
    private var startedActivities = 0

    fun install(application: Application) {
        startedActivities = 0
        application.registerActivityLifecycleCallbacks(this)
    }

    fun isAppVisible(): Boolean = startedActivities > 0

    override fun onActivityStarted(activity: Activity) {
        startedActivities++
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivities = (startedActivities - 1).coerceAtLeast(0)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
