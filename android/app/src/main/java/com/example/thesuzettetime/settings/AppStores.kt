package com.example.thesuzettetime.settings

import android.content.Context
import androidx.datastore.core.DataStore
import com.example.thesuzettetime.feedback.FeedbackRepository
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Application-wide access to the settings. */
fun Context.settingsRepository(): SettingsRepository = SettingsRepository(applicationContext.settingsStore)

private val Context.feedbackStore: DataStore<Preferences> by preferencesDataStore(name = "feedback")

/** Thumbs up/down votes (F28), kept on the phone (own DataStore, no Room table). */
fun Context.feedbackRepository(): FeedbackRepository = FeedbackRepository(applicationContext.feedbackStore)
