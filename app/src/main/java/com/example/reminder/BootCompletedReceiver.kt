package com.example.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.telemetry.DexAnalytics
import com.example.widget.DexCalcWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "BootCompletedReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        Log.i(TAG, "Received system broadcast: $action")

        val validActions = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED
        )

        if (action in validActions) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val scheduler = AndroidReminderScheduler(context)
                    scheduler.rescheduleAllActiveReminders()

                    // Refresh widgets after reboot/time change
                    DexCalcWidgetUpdater.updateAll(context)

                    DexAnalytics.logEvent("system_event_rescheduled", mapOf("action" to action))
                } catch (e: Exception) {
                    Log.e(TAG, "Error handling system broadcast $action", e)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
