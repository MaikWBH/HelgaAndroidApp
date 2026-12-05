package com.helga.android.wear

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status

/**
 * Ongoing Activity „Einkauf läuft": Symbol am Zifferblatt bzw. in den letzten Apps, ein Tipp
 * führt zurück in die Liste. Startet beim ersten Haken, endet wenn nichts mehr offen ist oder
 * spätestens nach [TIMEOUT_MS]. Ohne Benachrichtigungs-Berechtigung passiert still nichts.
 */
class ShoppingOngoingNotifier(private val context: Context) {

    private val manager = NotificationManagerCompat.from(context)

    fun isActive(): Boolean =
        context.getSystemService(NotificationManager::class.java)
            .activeNotifications.any { it.id == NOTIFICATION_ID }

    @SuppressLint("MissingPermission") // geprüft in canNotify()
    fun show(listName: String, openCount: Int) {
        if (!canNotify()) return
        ensureChannel()

        val touchIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val statusText = context.getString(R.string.wear_open_items, openCount)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_cart)
            .setContentTitle(listName)
            .setContentText(statusText)
            .setContentIntent(touchIntent)
            .setOngoing(true)
            .setSilent(true)
            .setTimeoutAfter(TIMEOUT_MS)

        OngoingActivity.Builder(context, NOTIFICATION_ID, builder)
            .setStaticIcon(R.drawable.ic_cart)
            .setTouchIntent(touchIntent)
            .setStatus(Status.Builder().addTemplate(statusText).build())
            .build()
            .apply(context)

        manager.notify(NOTIFICATION_ID, builder.build())
    }

    fun stop() {
        manager.cancel(NOTIFICATION_ID)
    }

    private fun canNotify(): Boolean {
        val permissionGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        return permissionGranted && manager.areNotificationsEnabled()
    }

    private fun ensureChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.wear_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        )
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private companion object {
        const val CHANNEL_ID = "helga_shopping_ongoing"
        const val NOTIFICATION_ID = 1001
        const val TIMEOUT_MS = 3L * 60 * 60 * 1000 // 3 Stunden
    }
}
