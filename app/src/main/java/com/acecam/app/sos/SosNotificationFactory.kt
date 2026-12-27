package com.acecam.app.sos

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.acecam.app.MainActivity
import com.acecam.app.R

/**
 * Builds and manages notifications for [SosDispatchService] (countdown, refinement,
 * SOS Live status, and WhatsApp tap-to-open fallback).
 */
internal object SosNotificationFactory {
    const val CHANNEL_ID = "acecam_sos_channel"
    const val NOTIFICATION_ID = 1002
    const val NOTIFICATION_ID_WA_FALLBACK = 1004

    fun ensureNotificationChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Emergency SOS",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Active SOS countdown, GPS refinement, and SOS Live updates"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    fun buildServiceNotification(
        context: Context,
        contentText: String,
        isArabic: Boolean,
        showCancel: Boolean,
        showStopAction: Boolean,
        isLiveMode: Boolean
    ): Notification {
        val openAppIntent = PendingIntent.getActivity(
            context,
            10,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (isArabic) "طوارئ AceCam" else "AceCam SOS"
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_record)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent)

        if (showCancel) {
            val cancelPi = PendingIntent.getService(
                context,
                11,
                Intent(context, SosDispatchService::class.java).setAction(SosDispatchService.ACTION_CANCEL_COUNTDOWN),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, if (isArabic) "إلغاء" else "Cancel", cancelPi)
        }
        if (showStopAction) {
            val stopPi = PendingIntent.getService(
                context,
                12,
                Intent(context, SosDispatchService::class.java).setAction(SosDispatchService.ACTION_STOP_LIVE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val stopLabel = when {
                isLiveMode && isArabic -> "إيقاف SOS Live"
                isLiveMode -> "Stop SOS Live"
                isArabic -> "إيقاف"
                else -> "Stop"
            }
            builder.addAction(0, stopLabel, stopPi)
        }

        return builder.build()
    }

    fun postWhatsAppTapNotification(
        context: Context,
        notificationManager: NotificationManager,
        waIntent: Intent,
        isArabic: Boolean,
        failedDirect: Boolean
    ) {
        val pi = PendingIntent.getActivity(
            context,
            19,
            waIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (isArabic) "اضغط لفتح واتساب وإرسال الاستغاثة" else "Tap to Open WhatsApp & Send SOS"
        val body = if (isArabic) {
            if (failedDirect) "اضغط هنا لإرسال رسالة الاستغاثة جاهزة عبر واتساب"
            else "رسالة الاستغاثة جاهزة على واتساب عند فتح الشاشة"
        } else {
            if (failedDirect) "Tap here to send your pre-filled SOS on WhatsApp"
            else "Your SOS message is ready on WhatsApp when you unlock"
        }
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_record)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { notificationManager.notify(NOTIFICATION_ID_WA_FALLBACK, notif) }
    }
}
