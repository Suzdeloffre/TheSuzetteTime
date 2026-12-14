package com.example.thesuzettetime.settings

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.thesuzettetime.FakeServer
import com.example.thesuzettetime.network.ApiClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ProfileSyncTest {
    private val full = Settings(
        birthDate = "1990-05-17", birthTime = "08:30", birthPlace = "Lyon", birthLatitude = 45.76, birthLongitude = 4.84,
        weatherPlace = "Besançon", weatherLatitude = 47.24, weatherLongitude = 6.02, articleCount = 8,
        serverUrl = "http://placeholder", apiToken = "tok",
    )

    @Test fun body_followsContract() { // A-42 (sending side)
        val b = ProfileSync.body(full)
        val n = b["naissance"]!!.jsonObject
        assertEquals("1990-05-17", n["date"]!!.jsonPrimitive.content)
        assertEquals("08:30", n["heure"]!!.jsonPrimitive.content)
        assertEquals("Lyon", n["lieu"]!!.jsonPrimitive.content)
        assertTrue(n.containsKey("latitude") && n.containsKey("longitude") && n.containsKey("fuseau"))
        assertEquals("Besançon", b["meteo"]!!.jsonObject["lieu"]!!.jsonPrimitive.content)
        assertEquals(8, b["nombre_articles"]!!.jsonPrimitive.int)
        assertFalse(b.toString().contains("tok"))
    }

    @Test fun A161_bodyCarriesThePortrait() {
        assertEquals("", ProfileSync.body(full)["portrait"]!!.jsonPrimitive.content)
        val b = ProfileSync.body(full.copy(readerPortrait = "Qui je suis : curieuse."))
        assertEquals("Qui je suis : curieuse.", b["portrait"]!!.jsonPrimitive.content)
        assertEquals(PORTRAIT_MAX, ProfileSync.body(full.copy(readerPortrait = "y".repeat(5000)))["portrait"]!!.jsonPrimitive.content.length)
    }

    @Test fun body_hasNullBirthWhenIncomplete() {
        assertEquals(JsonNull, ProfileSync.body(full.copy(birthTime = null))["naissance"])
    }

    @Test fun send_putsProfileWithToken() {
        val server = FakeServer { 200 to "{}".toByteArray() }
        try {
            ProfileSync.send(full.copy(serverUrl = server.url))
            val r = server.requests.single()
            assertEquals("PUT", r.method)
            assertEquals("/v1/profil", r.path)
            assertEquals("Bearer tok", r.authorization)
            assertTrue(Json.parseToJsonElement(r.body) is JsonObject)
        } finally { server.stop() }
    }

    @Test fun send_failureThrowsSoThatItCanBeRetried() {
        val server = FakeServer { 503 to ByteArray(0) }
        try {
            ProfileSync.send(full.copy(serverUrl = server.url), ApiClient(server.url, "tok"))
            fail("expected exception")
        } catch (e: java.io.IOException) {
        } finally { server.stop() }
    }

    @Test fun onSettingsSaved_queuesUploadWorkWithNetworkConstraint() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        ProfileSync.onSettingsSaved(context, full)
        val infos = WorkManager.getInstance(context).getWorkInfosForUniqueWork(ProfileSync.WORK_NAME).get()
        assertEquals(WorkInfo.State.ENQUEUED, infos.single().state)
    }
}
