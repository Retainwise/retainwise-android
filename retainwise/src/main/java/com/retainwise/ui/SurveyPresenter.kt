package com.retainwise.ui

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.retainwise.core.Presenter
import com.retainwise.core.SurveySession
import com.retainwise.internal.ActivityTracker

/**
 * Puts sessions on screen over the current Activity (main thread only). When no Activity is in front, the survey
 * waits for the next one. When its Activity goes away (rotation, navigation), the survey moves to the next Activity
 * on the same step.
 */
internal class SurveyPresenter(
    private val tracker: ActivityTracker,
    private val apiHost: String,
) : Presenter, ActivityTracker.Listener {
    private val main = Handler(Looper.getMainLooper())
    private val images = ImageLoader()
    private var session: SurveySession? = null
    private var dialog: SurveyDialog? = null

    override fun present(session: SurveySession) {
        main.post {
            safe {
                dialog?.destroy(false)
                dialog = null
                this.session = session
                attach()
            }
        }
    }

    override fun dismiss(session: SurveySession) {
        main.post {
            safe {
                if (this.session === session) {
                    this.session = null
                    dialog?.destroy(true)
                    dialog = null
                }
            }
        }
    }

    private fun attach() {
        val s = session ?: return
        if (s.isClosed) {
            session = null
            return
        }
        if (dialog != null) return
        val activity = tracker.current ?: return // waits for onResumed
        val d = SurveyDialog(activity, s, apiHost, images) { dlg, finished -> userClosed(dlg, finished) }
        dialog = d
        try {
            if (!d.present()) {
                dialog = null
                d.destroy(false)
            }
        } catch (t: Throwable) {
            Log.d("retainwise", "could not show the survey", t)
            dialog = null
            d.destroy(false)
            session = null
            s.close(true)
        }
    }

    private fun userClosed(d: SurveyDialog, finished: Boolean) {
        val s = d.session
        if (dialog === d) dialog = null
        if (session === s) session = null
        d.destroy(true)
        s.close(finished)
    }

    override fun onResumed(activity: Activity) {
        safe { attach() }
    }

    override fun onStopped(activity: Activity) {
        safe { dialog?.takeIf { it.activity === activity }?.pause() }
    }

    override fun onDestroyed(activity: Activity) {
        safe {
            val d = dialog
            if (d != null && d.activity === activity) {
                d.destroy(false) // the session stays: it comes back on the next Activity, same step
                dialog = null
            }
        }
    }

    private inline fun safe(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            Log.d("retainwise", "presenter failed", t)
        }
    }
}
