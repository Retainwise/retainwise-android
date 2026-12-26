package com.retainwise.core

import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class HttpResponse(val status: Int, val body: String)

/** The HTTP layer, swappable so tests run offline. Throws IOException on network failure. */
interface HttpTransport {
    @Throws(IOException::class)
    fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): HttpResponse
}

/** Plain HttpURLConnection: no third-party client. */
class UrlConnectionTransport : HttpTransport {
    override fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): HttpResponse {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.useCaches = false
            conn.instanceFollowRedirects = false
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            for ((k, v) in headers) conn.setRequestProperty(k, v)
            conn.setFixedLengthStreamingMode(body.size)
            conn.outputStream.use { it.write(body) }
            val status = conn.responseCode
            val stream = if (status >= 400) conn.errorStream else conn.inputStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            return HttpResponse(status, text)
        } finally {
            conn.disconnect()
        }
    }
}

sealed class ApiResult {
    class Ok(val json: JSONObject) : ApiResult()

    /** status 0: the network failed (offline, timeout, DNS). */
    class Failed(val status: Int, val code: String?, val message: String?) : ApiResult() {
        /** Network errors and 5xx are kept and retried; 4xx never is. */
        val retryable: Boolean get() = status == 0 || status >= 500
    }
}

class ApiClient(private val config: Config, private val http: HttpTransport) {
    fun post(path: String, body: JSONObject): ApiResult =
        send(path, "application/json", body.toString().toByteArray(Charsets.UTF_8), TIMEOUT_MS)

    /** A file as it is: a voice note's recording. */
    fun upload(path: String, type: String, body: ByteArray): ApiResult = send(path, type, body, UPLOAD_TIMEOUT_MS)

    private fun send(path: String, type: String, body: ByteArray, timeoutMs: Int): ApiResult {
        val headers = mapOf(
            "Content-Type" to type,
            "Accept" to "application/json",
            "X-Retainwise-Key" to config.key,
            "X-Retainwise-Client" to config.client,
        )
        val res = try {
            http.post(config.apiHost + "/api/v1/" + path, headers, body, timeoutMs)
        } catch (e: Exception) {
            return ApiResult.Failed(0, "network", e.message ?: e.javaClass.simpleName)
        }
        val json = try {
            if (res.body.isBlank()) JSONObject() else JSONObject(res.body)
        } catch (e: JSONException) {
            JSONObject()
        }
        if (res.status in 200..299) return ApiResult.Ok(json)
        val err = json.optJSONObject("error")
        return ApiResult.Failed(res.status, Json.str(err, "code"), Json.str(err, "message"))
    }

    companion object {
        /** A slow or dead API must never hold up the queue (answers wait behind it): give up after 10 seconds. */
        const val TIMEOUT_MS = 10_000

        /** Recordings go up on a thread of their own, so a slow line may take longer (as in the widget). */
        const val UPLOAD_TIMEOUT_MS = 60_000
    }
}
