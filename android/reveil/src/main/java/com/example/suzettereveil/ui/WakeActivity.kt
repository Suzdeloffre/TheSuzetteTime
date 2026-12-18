package com.example.suzettereveil.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.suzettereveil.radio.RadioController
import com.example.suzettereveil.radio.RadioService
import com.google.common.util.concurrent.ListenableFuture

/**
 * Wake-up screen, opened by the alarm's full-screen notification (also over the lock screen) and by the
 * "Rallumer le réveil" button. Drives the wake-up service through the existing MediaController.
 */
class WakeActivity : ComponentActivity() {

    private var future: ListenableFuture<MediaController>? = null
    private var controller: RadioController? = null
    private var state by mutableStateOf(WakeUiState())

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
    }

    private fun refresh() {
        val c = controller ?: return
        state = WakeUiState(c.currentTitle, c.isPlaying)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SuzetteTheme {
                WakeScreen(
                    state = state,
                    onToggle = { controller?.toggle(); refresh() },
                    onStop = { RadioService.stop(this); finish() },
                    onSnooze = { RadioService.snooze(this); finish() },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val f = MediaController.Builder(this, SessionToken(this, ComponentName(this, RadioService::class.java))).buildAsync()
        future = f
        f.addListener({
            val mc = runCatching { f.get() }.getOrNull() ?: return@addListener
            mc.addListener(listener)
            controller = RadioController(mc)
            refresh()
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onStop() {
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
        super.onStop()
    }

    companion object {
        fun intent(context: Context): Intent =
            Intent(context, WakeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}
