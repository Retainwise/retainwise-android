package com.retainwise.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import com.retainwise.internal.AndroidDevice

/**
 * An invisible Activity that asks for the microphone, so the SDK gets the answer without the host app forwarding
 * onRequestPermissionsResult. Started only when the person taps "Record a voice note".
 */
class PermissionActivity : Activity() {
    internal enum class Result { GRANTED, DENIED, BLOCKED, CANCELLED }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            try {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST)
            } catch (e: Exception) {
                deliver(Result.CANCELLED)
                finishQuietly()
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
        deliver(
            when {
                granted -> Result.GRANTED
                shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) -> Result.DENIED
                else -> Result.BLOCKED // "Don't ask again", or turned off in Settings: Android won't show the prompt
            }
        )
        finishQuietly()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing && !isChangingConfigurations) deliver(Result.CANCELLED) // no-op when already answered
    }

    @Suppress("DEPRECATION")
    private fun finishQuietly() {
        finish()
        overridePendingTransition(0, 0)
    }

    internal companion object {
        private const val REQUEST = 0x5257
        private var pending: ((Result) -> Unit)? = null

        fun granted(context: Context): Boolean =
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        /** True when the app declares RECORD_AUDIO in its manifest and the device has a microphone. */
        fun declared(context: Context): Boolean {
            declaredCache?.let { return it }
            val ok = try {
                val info = AndroidDevice.packageInfo(context, PackageManager.GET_PERMISSIONS)
                val requested = info?.requestedPermissions
                requested != null && requested.contains(Manifest.permission.RECORD_AUDIO) &&
                    context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)
            } catch (e: Exception) {
                false
            }
            declaredCache = ok
            return ok
        }

        private var declaredCache: Boolean? = null

        /** Main thread. The callback runs once, on the main thread. */
        @Suppress("DEPRECATION")
        fun request(from: Activity, callback: (Result) -> Unit) {
            deliver(Result.CANCELLED) // an older request nobody answered
            pending = callback
            try {
                from.startActivity(Intent(from, PermissionActivity::class.java))
                from.overridePendingTransition(0, 0)
            } catch (e: Exception) {
                deliver(Result.CANCELLED)
            }
        }

        /** The person left the survey: forget the callback. */
        fun cancel(callback: (Result) -> Unit) {
            if (pending === callback) pending = null
        }

        private fun deliver(r: Result) {
            val cb = pending
            pending = null
            try {
                cb?.invoke(r)
            } catch (e: Exception) {
                // never crash the host
            }
        }
    }
}
