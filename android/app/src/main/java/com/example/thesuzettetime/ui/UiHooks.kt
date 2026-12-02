package com.example.thesuzettetime.ui

import android.content.Context
import com.example.thesuzettetime.settings.Settings
import com.example.thesuzettetime.ui.reports.FakeReportSource
import com.example.thesuzettetime.ui.reports.ReportSource

/**
 * Plug points for the network layer (set once at application start):
 * [reportSource] serves the reports screen, [onSettingsSaved] runs after settings are stored (e.g. ProfileSync).
 */
object UiHooks {
    var reportSource: ReportSource = FakeReportSource(emptyMap())
    var onSettingsSaved: (Context, Settings) -> Unit = { _, _ -> }
}
