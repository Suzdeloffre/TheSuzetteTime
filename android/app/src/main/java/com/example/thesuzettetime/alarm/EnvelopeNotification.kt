package com.example.thesuzettetime.alarm

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.example.thesuzettetime.R
import com.example.thesuzettetime.radio.RadioService
import com.example.thesuzettetime.ui.LetterActivity

/** The "envelope" notification: big vector picture of an envelope, link to the letter screen. */
object EnvelopeNotification {
    const val CHANNEL_ID = "envelope"
    const val NOTIFICATION_ID = 1
    const val LISTEN_LABEL = "Écouter"

    fun post(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Enveloppe du matin", NotificationManager.IMPORTANCE_HIGH)
        )
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val open = PendingIntent.getActivity(
            context, 0, LetterActivity.intent(context),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // "Écouter" starts the radio without opening the letter. The exact label matters: Satanael (on the computer)
        // triggers this action by its name through KDE Connect.
        val listen = PendingIntent.getForegroundService(
            context, 1, Intent(context, RadioService::class.java).setAction(RadioService.ACTION_START_RADIO),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val picture = ContextCompat.getDrawable(context, R.drawable.envelope)!!.toBitmap(800, 520)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_envelope)
            .setContentTitle("The Suzette Time")
            .setContentText("Une lettre vous attend.")
            .setStyle(NotificationCompat.BigPictureStyle().bigPicture(picture).bigLargeIcon(null as android.graphics.Bitmap?))
            .setContentIntent(open)
            .addAction(R.drawable.ic_stat_owl, LISTEN_LABEL, listen)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
        nm.notify(NOTIFICATION_ID, builder.build())
    }
}
