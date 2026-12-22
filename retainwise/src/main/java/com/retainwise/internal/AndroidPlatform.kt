package com.retainwise.internal

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.LocaleList
import android.util.Log
import com.retainwise.core.DeviceInfo
import com.retainwise.core.KeyValueStore
import com.retainwise.core.Logger

internal const val TAG = "retainwise"

/** Ids, the outbox and visit clocks live in the app's private SharedPreferences file "com.retainwise". */
internal class AndroidStore(context: Context) : KeyValueStore {
    private val prefs: SharedPreferences = context.getSharedPreferences("com.retainwise", Context.MODE_PRIVATE)

    override fun get(key: String): String? = try {
        prefs.getString(key, null)
    } catch (e: Exception) {
        null
    }

    override fun put(key: String, value: String?) {
        try {
            val e = prefs.edit()
            if (value == null) e.remove(key) else e.putString(key, value)
            e.apply()
        } catch (e: Exception) {
            Log.d(TAG, "storage failed", e)
        }
    }
}

internal class AndroidLogger(private val debug: Boolean) : Logger {
    override fun debug(message: String, error: Throwable?) {
        if (!debug) return
        if (error != null) Log.d(TAG, message, error) else Log.d(TAG, message)
    }

    override fun warn(message: String) {
        Log.w(TAG, message)
    }
}

internal class AndroidDevice(context: Context) : DeviceInfo {
    override val appVersion: String? = versionName(context)
    override val osVersion: String? = Build.VERSION.RELEASE
    override val device: String = try {
        if (context.resources.configuration.smallestScreenWidthDp >= 600) "tablet" else "phone"
    } catch (e: Exception) {
        "phone"
    }

    override val languages: List<String>
        get() = try {
            val list = LocaleList.getDefault()
            (0 until list.size()).map { list.get(it).toLanguageTag() }
        } catch (e: Exception) {
            emptyList()
        }

    companion object {
        fun versionName(context: Context): String? = try {
            packageInfo(context, 0)?.versionName
        } catch (e: Exception) {
            null
        }

        @Suppress("DEPRECATION")
        fun packageInfo(context: Context, flags: Int): PackageInfo? {
            val pm = context.packageManager
            return if (Build.VERSION.SDK_INT >= 33) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageInfo(context.packageName, flags)
            }
        }
    }
}

/** Retries kept answers as soon as the network returns (needs ACCESS_NETWORK_STATE, declared by this library). */
internal object NetworkWatcher {
    fun register(context: Context, callback: () -> Unit) {
        try {
            if (context.checkSelfPermission(Manifest.permission.ACCESS_NETWORK_STATE) != PackageManager.PERMISSION_GRANTED) return
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    try {
                        callback()
                    } catch (e: Exception) {
                        // never into the system callback
                    }
                }
            })
        } catch (e: Exception) {
            Log.d(TAG, "network callback unavailable", e)
        }
    }
}
