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
import com.example.thesuzettetime.ui.LetterActivity

/** The "envelope" notification: big vector picture of an envelope, link to the letter screen. */
object EnvelopeNotification {
    const val CHANNEL_ID = "envelope"
    const val NOTIFICATION_ID = 1

    fun post(context: Context, wake: Boolean) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Enveloppe du matin", NotificationManager.IMPORTANCE_HIGH)
        )
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val open = PendingIntent.getActivity(
            context, 0, LetterActivity.intent(context, wake),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val picture = ContextCompat.getDrawable(context, R.drawable.envelope)!!.toBitmap(800, 520)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_envelope)
            .setContentTitle("The Suzette Time")
            .setContentText("Une lettre vous attend.")
            .setStyle(NotificationCompat.BigPictureStyle().bigPicture(picture).bigLargeIcon(null as android.graphics.Bitmap?))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(if (wake) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
        if (wake && canUseFullScreen(context)) builder.setFullScreenIntent(open, true)
        nm.notify(NOTIFICATION_ID, builder.build())
    }

    fun canUseFullScreen(context: Context): Boolean =
        Build.VERSION.SDK_INT < 34 || context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
}
