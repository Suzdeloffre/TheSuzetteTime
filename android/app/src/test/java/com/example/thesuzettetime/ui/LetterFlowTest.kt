package com.example.thesuzettetime.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.thesuzettetime.TestEdition
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h2400dp")
class LetterFlowTest {
    @get:Rule val rule = createComposeRule()

    private fun show(radioEnabled: Boolean, onRadio: () -> Unit) = rule.setContent {
        SuzetteTheme {
            LetterScreen(TestEdition.sample(), 6, radioEnabled, wakeMode = false, onStartRadio = onRadio)
        }
    }

    @Test fun openingLetter_showsJournal() { // A-06
        show(true) {}
        rule.onNodeWithTag("seal").assertIsDisplayed()
        rule.onNodeWithTag("seal").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Un train de nuit relie Paris à Berlin").assertIsDisplayed()
    }

    @Test fun radioStartsOnlyWhenOptionEnabled() { // A-06
        var started = 0
        show(true) { started++ }
        rule.onNodeWithTag("seal").performClick()
        rule.waitForIdle()
        assertEquals(1, started)
    }

    @Test fun radioStaysOffWhenOptionDisabled() { // A-06
        var started = 0
        show(false) { started++ }
        rule.onNodeWithTag("seal").performClick()
        rule.waitForIdle()
        assertEquals(0, started)
        rule.onNodeWithText("Un train de nuit relie Paris à Berlin").assertIsDisplayed()
    }
}
