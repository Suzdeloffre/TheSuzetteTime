package com.example.thesuzettetime.network

import com.example.thesuzettetime.FakeServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ApiClientTest {
    private var status = 200
    private val server = FakeServer { status to "{\"ok\":true}".toByteArray() }

    @After fun tearDown() = server.stop()

    @Test fun sendsBearerToken() {
        ApiClient(server.url, "secret-token").getText("/v1/sante")
        assertEquals("Bearer secret-token", server.requests.single().authorization)
    }

    @Test fun unauthorizedIsReportedAsDedicatedException() {
        status = 401
        try {
            ApiClient(server.url, "bad").getText("/v1/editions/latest")
            fail("expected UnauthorizedException")
        } catch (e: UnauthorizedException) {
            assertEquals(401, e.code)
        }
    }

    @Test fun notFoundAndServerErrorsAreDistinguished() {
        status = 404
        try { ApiClient(server.url, "t").getText("/v1/editions/latest"); fail() } catch (e: NotFoundException) { }
        status = 500
        try { ApiClient(server.url, "t").getText("/v1/editions/latest"); fail() } catch (e: ApiException) { assertEquals(500, e.code) }
    }

    @Test fun requestsCarryNoPersonalData() {
        ApiClient(server.url, "t").getText("/v1/editions/latest")
        val seen = server.requests.single()
        assertEquals("", seen.body)
        assertFalse("no query string", seen.path.contains('?'))
        val everything = (seen.headers.flatMap { it.value } + seen.path).joinToString(" ").lowercase()
        listOf("agenda", "tache", "task", "calendar", "naissance").forEach { assertFalse(it, everything.contains(it)) }
        assertTrue(seen.headers.keys.map { it.lowercase() }.all { it in setOf("authorization", "accept", "user-agent", "host", "connection") })
    }

    @Test fun tokenIsNotSentToAnotherHost() {
        val other = FakeServer { 200 to "x".toByteArray() }
        try {
            ApiClient(server.url, "secret").getText(other.url + "/audio.mp3")
            assertEquals(null, other.requests.single().authorization)
        } finally { other.stop() }
    }
}
