package com.example.thesuzettetime.network

import com.example.thesuzettetime.FakeServer
import com.example.thesuzettetime.settings.Settings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ServerReportSourceTest {
    @Test fun listsDatesAndReadsMarkdownFromServer() = runBlocking { // A-37 (server side of the screen)
        val server = FakeServer { req ->
            when {
                req.path.startsWith("/v1/rapports") ->
                    200 to """[{"date":"2026-12-03","entonnoir":{}},{"date":"2026-12-02","entonnoir":{}}]""".toByteArray()
                req.path == "/v1/editions/2026-12-03/fichiers/rapport.md" -> 200 to "# Rapport".toByteArray()
                else -> 404 to ByteArray(0)
            }
        }
        try {
            val s = Settings(serverUrl = server.url, apiToken = "jeton-test")
            val source = ServerReportSource({ s })
            assertEquals(listOf("2026-12-03", "2026-12-02"), source.dates())
            assertEquals("# Rapport", source.markdown("2026-12-03"))
            assertNull(source.markdown("2026-12-01"))
            assertEquals("Bearer jeton-test", server.requests.first().authorization)
        } finally {
            server.stop()
        }
    }

    @Test fun withoutServerShowsNothing() = runBlocking {
        val source = ServerReportSource({ Settings() })
        assertEquals(emptyList<String>(), source.dates())
        assertNull(source.markdown("2026-12-03"))
    }
}
