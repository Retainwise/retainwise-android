package com.retainwise.internal

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.retainwise.ui.PermissionActivity
import java.lang.ref.WeakReference

/**
 * Knows the Activity on screen, so a survey can be shown over it, and when the app comes back to the foreground.
 * Main thread only (ActivityLifecycleCallbacks are). Holds activities weakly.
 */
internal class ActivityTracker : Application.ActivityLifecycleCallbacks {
    interface Listener {
        fun onResumed(activity: Activity)
        fun onStopped(activity: Activity)
        fun onDestroyed(activity: Activity)
    }

    private var resumed: WeakReference<Activity>? = null
    private var started = 0
    private var everStarted = false

    var listener: Listener? = null
    var onForeground: (() -> Unit)? = null

    /** The resumed Activity, if it is still usable. */
    val current: Activity?
        get() {
            val a = resumed?.get() ?: return null
            return if (a.isFinishing || a.isDestroyed) null else a
        }

    /** When configure is called from an Activity, start with it. */
    fun seed(activity: Activity) {
        if (activity !is PermissionActivity) resumed = WeakReference(activity)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}

    override fun onActivityStarted(activity: Activity) {
        if (activity is PermissionActivity) return
        started++
        if (started == 1) {
            if (everStarted) safe { onForeground?.invoke() }
            everStarted = true
        }
    }

    override fun onActivityResumed(activity: Activity) {
        if (activity is PermissionActivity) return
        resumed = WeakReference(activity)
        safe { listener?.onResumed(activity) }
    }

    override fun onActivityPaused(activity: Activity) {}

    override fun onActivityStopped(activity: Activity) {
        if (activity is PermissionActivity) return
        started = Math.max(0, started - 1)
        safe { listener?.onStopped(activity) }
    }

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}

    override fun onActivityDestroyed(activity: Activity) {
        if (resumed?.get() === activity) resumed = null
        safe { listener?.onDestroyed(activity) }
    }

    private inline fun safe(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            android.util.Log.d(TAG, "lifecycle callback failed", t)
        }
    }
}
