package com.example.suzettereveil.data

import java.net.HttpURLConnection
import java.net.URL

/** Minimal HTTP GET, so that the clients can be tested with a fake. Throws on any network error or non-2xx answer. */
fun interface HttpFetcher {
    fun get(url: String, headers: Map<String, String>, timeoutMs: Int): String
}

/** The real one, on HttpURLConnection (no extra dependency). */
object UrlFetcher : HttpFetcher {
    override fun get(url: String, headers: Map<String, String>, timeoutMs: Int): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.requestMethod = "GET"
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            c.setRequestProperty("Accept", "application/json")
            val code = c.responseCode
            if (code !in 200..299) throw java.io.IOException("HTTP $code")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
