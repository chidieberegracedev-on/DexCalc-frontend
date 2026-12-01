package com.example.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.data.db.ScheduleEntry
import com.example.data.db.ScheduleType
import com.example.ui.navigation.NavRoutes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object NotificationHelper {

    const val CHANNEL_ID_REMINDERS = "dexcalc_reminders"
    const val EXTRA_SCHEDULE_ID = "com.example.reminder.EXTRA_SCHEDULE_ID"
    const val EXTRA_DEEP_LINK_ROUTE = "com.example.reminder.EXTRA_DEEP_LINK_ROUTE"

    /**
     * Initializes the notification channel for DexCalc reminders.
     * Guaranteed safe to call multiple times.
     */
    fun createReminderNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            
            // Check if channel already exists so we don't clobber user overrides
            if (notificationManager.getNotificationChannel(CHANNEL_ID_REMINDERS) == null) {
                val name = context.getString(R.string.notification_channel_reminders_name)
                val descriptionText = context.getString(R.string.notification_channel_reminders_desc)
                val importance = NotificationManager.IMPORTANCE_HIGH

                val channel = NotificationChannel(CHANNEL_ID_REMINDERS, name, importance).apply {
                    description = descriptionText
                    enableLights(true)
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 250, 150, 250)
                    setShowBadge(true)
                    val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    val audioAttributes = AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .build()
                    setSound(soundUri, audioAttributes)
                }

                notificationManager.createNotificationChannel(channel)
            }
        }
    }

    /**
     * Posts a notification for an active scheduled item.
     * Respects user privacy: only displays schedule title and timing/category context.
     * Never exposes financial amounts, personal notes, or calculation details.
     */
    fun postReminderNotification(context: Context, schedule: ScheduleEntry, linkedPlanTitle: String? = null) {
        createReminderNotificationChannel(context)

        val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
        val timeStr = if (schedule.allDay) "All day" else timeFormat.format(Date(schedule.startAt))

        val contextLine = buildString {
            if (!linkedPlanTitle.isNullOrBlank()) {
                append(linkedPlanTitle.trim())
                append(" • ")
            } else if (!schedule.category.isNullOrBlank()) {
                append(schedule.category.trim())
                append(" • ")
            }
            append(timeStr)
        }

        val targetRoute = NavRoutes.scheduleDetailRoute("schedule_${schedule.id}")
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = android.net.Uri.parse("dexcalc://notification/schedule_${schedule.id}")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_SCHEDULE_ID, schedule.id)
            putExtra(EXTRA_DEEP_LINK_ROUTE, targetRoute)
        }

        val requestCode = (schedule.id.hashCode() and 0x7FFFFFFF)
        val pendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val defaultSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID_REMINDERS)
            .setSmallIcon(R.drawable.ic_dexcalc_notification)
            .setContentTitle(schedule.title)
            .setContentText(contextLine)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setVibrate(longArrayOf(0, 250, 150, 250))
            .setSound(defaultSoundUri)

        try {
            val notificationManager = NotificationManagerCompat.from(context)
            if (notificationManager.areNotificationsEnabled()) {
                notificationManager.notify(requestCode, builder.build())
            }
        } catch (e: SecurityException) {
            // Handled gracefully when runtime permission is revoked
        } catch (e: Exception) {
            // Guard against system issues
        }
    }

    /**
     * Cancels any currently posted notification for this schedule id.
     */
    fun cancelNotification(context: Context, scheduleId: Long) {
        val requestCode = (scheduleId.hashCode() and 0x7FFFFFFF)
        NotificationManagerCompat.from(context).cancel(requestCode)
    }
}
