package com.example.thesuzettetime.ui.radio

import android.content.Context
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.thesuzettetime.R
import com.example.thesuzettetime.radio.RadioService
import com.example.thesuzettetime.ui.WakeActivity

/** Relaunches the wake-up radio of the day (same queue as the alarm) and opens the wake-up screen. */
fun relightWake(context: Context) {
    RadioService.startWakeRadio(context)
    context.startActivity(WakeActivity.intent(context))
}

/** "Rallumer le réveil": distinct from the journal radio button (own label and alarm-clock icon). */
@Composable
fun RelightWakeButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Button(onClick = { relightWake(context) }, modifier.padding(horizontal = 16.dp).testTag("relight_wake")) {
        Icon(painterResource(R.drawable.ic_alarm), contentDescription = null)
        Text("Rallumer le réveil", Modifier.padding(start = 8.dp))
    }
}
