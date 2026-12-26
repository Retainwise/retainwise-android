package com.retainwise.core

import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit

/** Small key-value storage (SharedPreferences on Android, a map in tests). Null removes the key. */
interface KeyValueStore {
    fun get(key: String): String?
    fun put(key: String, value: String?)
}

class MemoryStore : KeyValueStore {
    private val map = HashMap<String, String>()
    @Synchronized override fun get(key: String): String? = map[key]
    @Synchronized override fun put(key: String, value: String?) {
        if (value == null) map.remove(key) else map[key] = value
    }
}

fun interface Cancelable {
    fun cancel()
}

/**
 * The serial command queue. Every command and every network call runs on it, one at a time, in the order it was
 * queued: identify reaches the server before the next eligibility check, and answers arrive in order.
 */
interface Scheduler {
    fun execute(task: Runnable)
    fun schedule(delayMs: Long, task: Runnable): Cancelable
}

/** One background thread. A ScheduledThreadPoolExecutor keeps FIFO order for tasks queued with no delay. */
class ExecutorScheduler(name: String = "retainwise") : Scheduler {
    private val pool = ScheduledThreadPoolExecutor(1, ThreadFactory { r ->
        Thread(r, name).apply { isDaemon = true }
    })

    init {
        pool.removeOnCancelPolicy = true
    }

    override fun execute(task: Runnable) {
        try {
            pool.execute(task)
        } catch (e: RejectedExecutionException) {
            // shutting down: nothing to do
        }
    }

    override fun schedule(delayMs: Long, task: Runnable): Cancelable {
        return try {
            val f = pool.schedule(task, if (delayMs < 0) 0 else delayMs, TimeUnit.MILLISECONDS)
            Cancelable { f.cancel(false) }
        } catch (e: RejectedExecutionException) {
            Cancelable { }
        }
    }
}
