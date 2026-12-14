package com.example.thesuzettetime.settings

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.thesuzettetime.edition.EditionDownloadScheduler
import com.example.thesuzettetime.network.ApiClient
import com.example.thesuzettetime.network.UnauthorizedException
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.TimeUnit

/**
 * Sends the profile (birth data, weather place, article count) to the private server (PUT /v1/profil, F23).
 * Birth data goes only there and is never written to git. Agenda and tasks are not part of it.
 */
object ProfileSync {
    const val WORK_NAME = "profile-sync"

    /** JSON body of PUT /v1/profil, as defined in docs/contrat-edition.md. */
    fun body(s: Settings): JsonObject = buildJsonObject {
        val complete = s.birthDate != null && s.birthTime != null && s.birthPlace != null &&
            s.birthLatitude != null && s.birthLongitude != null
        if (complete) {
            put("naissance", buildJsonObject {
                put("date", s.birthDate)
                put("heure", s.birthTime)
                put("lieu", s.birthPlace)
                put("latitude", s.birthLatitude)
                put("longitude", s.birthLongitude)
                put("fuseau", java.time.ZoneId.systemDefault().id)
            })
        } else {
            put("naissance", JsonNull)
        }
        put("meteo", buildJsonObject {
            put("lieu", s.weatherPlace)
            put("latitude", s.weatherLatitude)
            put("longitude", s.weatherLongitude)
        })
        put("nombre_articles", s.articleCount)
        put("portrait", s.readerPortrait.take(PORTRAIT_MAX))
    }

    /** Immediate attempt (blocking). Throws on failure. No server configured: nothing to do. */
    fun send(s: Settings, client: ApiClient = ApiClient(s.serverUrl, s.apiToken)) {
        if (s.serverUrl.isBlank()) return
        client.putJson("/v1/profil", body(s).toString())
    }

    /**
     * To call after the settings are saved: queues the profile upload (retried later when offline)
     * and rebuilds the plan of the edition downloads.
     */
    fun onSettingsSaved(context: Context, s: Settings) {
        if (s.serverUrl.isBlank()) return
        val request = OneTimeWorkRequestBuilder<ProfileSyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        // REPLACE: only the latest settings matter.
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        EditionDownloadScheduler.reschedule(context, s)
    }
}

/** Reads the current settings when it runs, so a retried upload always sends the latest profile. */
class ProfileSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val s = applicationContext.settingsRepository().current()
        return try {
            ProfileSync.send(s)
            Result.success()
        } catch (e: UnauthorizedException) {
            Result.failure()
        } catch (e: Exception) {
            if (runAttemptCount >= MAX_ATTEMPTS) Result.failure() else Result.retry()
        }
    }

    companion object { const val MAX_ATTEMPTS = 8 }
}
