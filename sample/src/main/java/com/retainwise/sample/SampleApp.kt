package com.retainwise.sample

import android.app.Application
import com.retainwise.Retainwise
import com.retainwise.RetainwiseOptions

class SampleApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Retainwise.configure(this, BuildConfig.RETAINWISE_KEY, BuildConfig.RETAINWISE_HOST, RetainwiseOptions(debug = true))
        Retainwise.addListener { event -> android.util.Log.i("retainwise-sample", event.toString()) }
    }
}
