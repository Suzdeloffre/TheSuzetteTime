package com.example.thesuzettetime.ui

import android.app.Application
import android.content.ComponentName
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.thesuzettetime.radio.RadioService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The real letter screen: only a touch on the owl may start the radio. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h2400dp")
class LetterRadioGestureTest {
    private val compose = createAndroidComposeRule<LetterActivity>()

    // WorkManager must exist before the activity is launched by the compose rule.
    private val workManager = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                WorkManagerTestInitHelper.initializeTestWorkManager(
                    ApplicationProvider.getApplicationContext(),
                    Configuration.Builder().setMinimumLoggingLevel(Log.ERROR).setExecutor(SynchronousExecutor()).build(),
                )
                // Robolectric cannot connect a MediaController: leave the radio service unbound.
                val context = ApplicationProvider.getApplicationContext<Application>()
                shadowOf(context).declareComponentUnbindable(ComponentName(context, RadioService::class.java))
                base.evaluate()
            }
        }
    }

    @get:Rule val rules: RuleChain = RuleChain.outerRule(workManager).around(compose)

    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun openLetter() {
        compose.onNodeWithTag("seal").performClick()
        compose.waitForIdle()
    }

    @Test fun A263_openingTheLetterDoesNotStartTheRadio() {
        openLetter()
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun A266_owlOfTheLetterStartsTheRadioService() {
        openLetter()
        compose.onNodeWithTag("owl").performClick()
        compose.waitForIdle()
        val started = shadowOf(app).nextStartedService
        assertEquals(RadioService::class.java.name, started.component?.className)
        assertEquals(RadioService.ACTION_START_RADIO, started.action)
    }
}
