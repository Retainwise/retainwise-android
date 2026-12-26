package com.retainwise

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.retainwise.core.Config
import com.retainwise.core.Engine
import com.retainwise.core.ExecutorScheduler
import com.retainwise.core.UrlConnectionTransport
import com.retainwise.core.VoiceUploads
import com.retainwise.internal.ActivityTracker
import com.retainwise.internal.AndroidDevice
import com.retainwise.internal.AndroidLogger
import com.retainwise.internal.AndroidStore
import com.retainwise.internal.NetworkWatcher
import com.retainwise.internal.TAG
import com.retainwise.ui.SurveyPresenter
import com.retainwise.ui.VoiceRecorder
import java.util.concurrent.CopyOnWriteArrayList

/** Options for [Retainwise.configure]. */
class RetainwiseOptions @JvmOverloads constructor(
    /** Log what the SDK does (Logcat tag "retainwise"). Off in release builds, please. */
    val debug: Boolean = false,
    /** Language for surveys and built-in text, e.g. "de". Default: the device's languages. */
    val locale: String? = null,
)

/**
 * retainwise for Android: in-app NPS and feedback surveys.
 *
 * Every method is safe to call at any time, from any thread, and never throws. Calls made before [configure] are
 * queued and replayed in order once it runs. Call [configure] once, in `Application.onCreate`.
 */
object Retainwise {
    /** The SDK version, also sent as `X-Retainwise-Client: android/<version>`. */
    const val VERSION: String = Config.VERSION

    private val lock = Any()
    private var engine: Engine? = null
    private val pending = ArrayList<(Engine) -> Unit>()
    private val listeners = CopyOnWriteArrayList<RetainwiseListener>()
    private val main: Handler by lazy { Handler(Looper.getMainLooper()) }

    /**
     * Start the SDK with your publishable key (`pk_live_…` or `pk_test_…`) and your data region's host:
     * US `https://api.retainwise.io` (default), EU `https://api.eu.retainwise.io`, India `https://api.in.retainwise.io`.
     */
    @JvmStatic
    @JvmOverloads
    fun configure(context: Context, key: String, apiHost: String = Config.DEFAULT_HOST, options: RetainwiseOptions = RetainwiseOptions()) {
        guard {
            synchronized(lock) {
                if (engine != null) {
                    if (options.debug) Log.d(TAG, "configure was already called; ignoring this call")
                    return
                }
                if (!Config.validKey(key)) {
                    Log.w(TAG, "configure needs your publishable key (pk_live_… or pk_test_…)")
                    return
                }
                val host = Config.cleanHost(apiHost)
                if (host == null) {
                    Log.w(TAG, "apiHost must be an https:// address, e.g. https://api.retainwise.io")
                    return
                }
                val app = context.applicationContext ?: context
                val config = Config(key, host, options.debug, options.locale)
                val tracker = ActivityTracker()
                if (context is Activity) tracker.seed(context)
                (app as? Application)?.registerActivityLifecycleCallbacks(tracker)
                val presenter = SurveyPresenter(tracker, host)
                tracker.listener = presenter
                val store = AndroidStore(app)
                val http = UrlConnectionTransport()
                val logger = AndroidLogger(options.debug)
                val e = Engine(
                    config = config,
                    store = store,
                    http = http,
                    scheduler = ExecutorScheduler(),
                    device = AndroidDevice(app),
                    presenter = presenter,
                    emit = ::dispatch,
                    logger = logger,
                    voice = VoiceUploads(config, store, http, ExecutorScheduler("retainwise-voice"), VoiceRecorder.directory(app), logger),
                )
                engine = e
                tracker.onForeground = { e.onForeground() }
                NetworkWatcher.register(app) { e.onNetworkAvailable() }
                for (call in pending) call(e)
                pending.clear()
                // The first check waits for the code right after configure (identify, screen) to be queued first,
                // as the widget's setTimeout(check, 0) does.
                main.post { guard { e.start() } }
            }
        }
    }

    /**
     * Log in: tie answers to your user id. Traits (email, name, plan, …) target surveys and fill personal text like
     * `{{first_name | there}}`. [userHash] is HMAC-SHA256 hex of [userId] with your identity secret, made on your
     * server, when identity verification is on.
     */
    @JvmStatic
    @JvmOverloads
    fun identify(userId: String, traits: Map<String, Any?> = emptyMap(), userHash: String? = null) {
        val t = LinkedHashMap(traits)
        call { it.identify(userId, t, userHash) }
    }

    /** Record an event; surveys triggered by it may show. */
    @JvmStatic
    @JvmOverloads
    fun track(name: String, properties: Map<String, Any?> = emptyMap()) {
        val p = LinkedHashMap(properties)
        call { it.track(name, p) }
    }

    /** The screen the person is on, e.g. "Settings": used by screen rules, then checked like a page view. */
    @JvmStatic
    fun screen(name: String) = call { it.screen(name) }

    /** Put this person in a company (account), with its traits. */
    @JvmStatic
    @JvmOverloads
    fun group(id: String, traits: Map<String, Any?> = emptyMap()) {
        val t = LinkedHashMap(traits)
        call { it.group(id, t) }
    }

    /** Language ("de", "pt-BR") and country ("DE") your app knows better than the device. null leaves one as it is; "" clears it. */
    @JvmStatic
    @JvmOverloads
    fun set(language: String? = null, country: String? = null) = call { it.set(language, country) }

    /**
     * Open a survey from code by its key (or id). Its trigger and delay are skipped; who it's for and how often
     * still apply. [force] skips every rule: test keys and development only.
     */
    @JvmStatic
    @JvmOverloads
    fun show(survey: String, force: Boolean = false) = call { it.show(survey, force) }

    /** Close the survey on screen (not counted as dismissed by the person). */
    @JvmStatic
    fun close() = call { it.close() }

    /** Log out: closes any survey, forgets the user and starts a new anonymous id. */
    @JvmStatic
    fun reset() = call { it.reset() }

    /** Events (shown, answered, completed, thanks, closed), delivered on the main thread. */
    @JvmStatic
    fun addListener(listener: RetainwiseListener) {
        guard { listeners.addIfAbsent(listener) }
    }

    @JvmStatic
    fun removeListener(listener: RetainwiseListener) {
        guard { listeners.remove(listener) }
    }

    private fun call(fn: (Engine) -> Unit) {
        guard {
            synchronized(lock) {
                val e = engine
                if (e != null) fn(e) else if (pending.size < 200) pending.add(fn)
            }
        }
    }

    private fun dispatch(event: RetainwiseEvent) {
        if (listeners.isEmpty()) return
        main.post {
            for (l in listeners) {
                try {
                    l.onEvent(event)
                } catch (t: Throwable) {
                    Log.w(TAG, "a RetainwiseListener threw", t)
                }
            }
        }
    }

    private inline fun guard(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            Log.w(TAG, "retainwise call failed", t)
        }
    }
}
