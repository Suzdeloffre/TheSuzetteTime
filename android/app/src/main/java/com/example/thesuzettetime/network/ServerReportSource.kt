package com.example.thesuzettetime.network

import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.ui.reports.ReportSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** Reports screen backed by the server API (GET /v1/rapports, then the rapport.md file of each edition). */
class ServerReportSource(
    private val settings: suspend () -> Settings,
    private val client: (Settings) -> ApiClient = { ApiClient(it.serverUrl, it.apiToken) },
) : ReportSource {

    override suspend fun dates(): List<String> = withContext(Dispatchers.IO) {
        val s = settings()
        if (s.serverUrl.isBlank()) return@withContext emptyList()
        runCatching {
            val arr = JSONArray(client(s).getText("/v1/rapports?jours=90"))
            (0 until arr.length()).map { arr.getJSONObject(it).getString("date") }
        }.getOrDefault(emptyList())
    }

    override suspend fun markdown(date: String): String? = withContext(Dispatchers.IO) {
        val s = settings()
        if (s.serverUrl.isBlank()) return@withContext null
        runCatching { client(s).getText("/v1/editions/$date/fichiers/rapport.md") }.getOrNull()
    }
}
