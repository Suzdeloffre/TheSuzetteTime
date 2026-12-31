package com.example.thesuzettetime.feedback

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.thesuzettetime.network.ApiClient
import com.example.thesuzettetime.network.UnauthorizedException
import com.example.thesuzettetime.settings.feedbackRepository
import com.example.thesuzettetime.settings.settingsRepository
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.TimeUnit

/** Sends the votes to the server (PUT /v1/retours/{id}, docs/contrat-edition.md); a failed upload is retried later. */
object FeedbackSync {
    const val WORK_NAME = "feedback-sync"

    fun body(v: Vote): JsonObject = buildJsonObject {
        put("vote", v.vote)
        put("date", v.date)
        put("theme", v.theme)
        put("source", v.source)
        v.raison?.let { put("raison", it) }
        if (v.titre.isNotBlank()) put("titre", v.titre)
    }

    /** Sends every pending vote (blocking). Stops at the first failure and throws, so the rest stays pending. */
    suspend fun sendPending(repo: FeedbackRepository, client: ApiClient) {
        for (v in repo.pending()) {
            client.putJson("/v1/retours/${v.articleId}", body(v).toString())
            repo.markSent(v)
        }
    }

    /** Queues the upload: waits for the network and backs off when the server cannot be reached. */
    fun enqueue(context: Context) {
        val request = OneTimeWorkRequestBuilder<FeedbackSyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
}

class FeedbackSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val s = applicationContext.settingsRepository().current()
        if (s.serverUrl.isBlank()) return Result.success() // demo mode: votes stay on the phone
        return try {
            FeedbackSync.sendPending(applicationContext.feedbackRepository(), ApiClient(s.serverUrl, s.apiToken))
            Result.success()
        } catch (e: UnauthorizedException) {
            Result.failure()
        } catch (e: Exception) {
            if (runAttemptCount >= MAX_ATTEMPTS) Result.failure() else Result.retry()
        }
    }

    companion object {
        const val MAX_ATTEMPTS = 8
    }
}
