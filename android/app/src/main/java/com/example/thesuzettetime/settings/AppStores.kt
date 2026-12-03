package com.example.thesuzettetime.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Application-wide access to the settings. */
fun Context.settingsRepository(): SettingsRepository = SettingsRepository(applicationContext.settingsStore)
