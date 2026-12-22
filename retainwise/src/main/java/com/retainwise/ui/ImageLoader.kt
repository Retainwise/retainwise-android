package com.retainwise.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.View
import android.widget.ImageView
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory

/** Loads the survey's logo and message pictures on its own thread (never on the answer queue). */
internal class ImageLoader {
    private val pool: ExecutorService = Executors.newSingleThreadExecutor(ThreadFactory { r ->
        Thread(r, "retainwise-images").apply { isDaemon = true }
    })
    private val main = Handler(Looper.getMainLooper())
    private val cache = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    /** Shows the picture when it arrives; the view stays hidden if it never does. */
    fun load(url: String, into: ImageView) {
        val hit = cache.get(url)
        if (hit != null) {
            into.setImageBitmap(hit)
            into.visibility = View.VISIBLE
            return
        }
        into.tag = url
        try {
            pool.execute {
                val bmp = fetch(url)
                if (bmp != null) {
                    cache.put(url, bmp)
                    main.post {
                        if (into.tag == url) {
                            into.setImageBitmap(bmp)
                            into.visibility = View.VISIBLE
                        }
                    }
                }
            }
        } catch (e: Exception) {
            // rejected: no picture
        }
    }

    private fun fetch(url: String): Bitmap? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.instanceFollowRedirects = true
            if (conn.responseCode != 200) return null
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BYTES) return null
                }
            }
            decode(out.toByteArray())
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options()
        bounds.inJustDecodeBounds = true
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_SIDE || bounds.outHeight / (sample * 2) >= MAX_SIDE) sample *= 2
        val opts = BitmapFactory.Options()
        opts.inSampleSize = sample
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    companion object {
        private const val MAX_BYTES = 4 * 1024 * 1024
        private const val MAX_SIDE = 1200
    }
}
