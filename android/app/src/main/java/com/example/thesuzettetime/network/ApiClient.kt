package com.example.thesuzettetime.network

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** HTTP error answered by the server. */
open class ApiException(val code: Int, message: String) : IOException(message)

/** The bearer token is missing or refused (HTTP 401 or 403). */
class UnauthorizedException(code: Int = 401) : ApiException(code, "Jeton refusé par le serveur")

/** The requested resource does not exist (HTTP 404), for instance no edition yet. */
class NotFoundException : ApiException(404, "Introuvable sur le serveur")

/**
 * Minimal client of the V1 server API (docs/contrat-edition.md).
 * Only the bearer token is sent as credentials; agenda and tasks never go through this class.
 * Calls are blocking: run them off the main thread.
 */
class ApiClient(
    baseUrl: String,
    private val token: String,
    private val connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
    private val readTimeoutMs: Int = READ_TIMEOUT_MS,
) {
    private val base = baseUrl.trim().trimEnd('/')

    fun getText(path: String): String {
        val conn = open("GET", path, null)
        try {
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    /** Downloads [path] (relative to the server, or an absolute URL) into [target], atomically. */
    fun download(path: String, target: File) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".part")
        val conn = open("GET", path, null)
        try {
            conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            if (!tmp.renameTo(target)) tmp.copyTo(target, overwrite = true)
        } finally {
            conn.disconnect()
            tmp.delete()
        }
    }

    fun putJson(path: String, body: String) {
        val conn = open("PUT", path, body.toByteArray(Charsets.UTF_8))
        try {
            conn.inputStream.close()
        } finally {
            conn.disconnect()
        }
    }

    private fun open(method: String, path: String, body: ByteArray?): HttpURLConnection {
        val absolute = path.startsWith("http://") || path.startsWith("https://")
        val url = URL(if (absolute) path else base + (if (path.startsWith("/")) path else "/$path"))
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = connectTimeoutMs
        conn.readTimeout = readTimeoutMs
        conn.setRequestProperty("Accept", "application/json, audio/*, text/*")
        conn.setRequestProperty("User-Agent", "TheSuzetteTime")
        // The token is only sent to the configured server, never to a third-party host.
        if (token.isNotBlank() && (!absolute || sameHost(url))) conn.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setFixedLengthStreamingMode(body.size)
            conn.outputStream.use { it.write(body) }
        }
        val code = conn.responseCode
        if (code in 200..299) return conn
        conn.disconnect()
        throw when (code) {
            401, 403 -> UnauthorizedException(code)
            404 -> NotFoundException()
            else -> ApiException(code, "Erreur $code du serveur")
        }
    }

    private fun sameHost(url: URL): Boolean {
        val b = URL(base)
        return b.host == url.host && b.port == url.port
    }

    companion object {
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 30_000
    }
}
