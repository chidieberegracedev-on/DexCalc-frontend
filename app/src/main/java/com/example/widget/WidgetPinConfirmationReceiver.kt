package com.example.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * BroadcastReceiver invoked by Android's AppWidgetManager only when the user actually confirms
 * placing a widget on their home screen via the system pin dialog.
 */
class WidgetPinConfirmationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val widgetTitle = intent?.getStringExtra(EXTRA_WIDGET_TITLE) ?: "Widget"
        Toast.makeText(
            context.applicationContext,
            "$widgetTitle added to your home screen",
            Toast.LENGTH_SHORT
        ).show()

        notifyPinConfirmed()
        CoroutineScope(Dispatchers.IO).launch {
            DexCalcWidgetUpdater.updateAll(context.applicationContext)
        }
    }

    companion object {
        const val EXTRA_WIDGET_ID = "extra_widget_id"
        const val EXTRA_WIDGET_TITLE = "extra_widget_title"

        private val _pinEventsCounter = MutableStateFlow(0L)
        val pinEventsCounter: StateFlow<Long> = _pinEventsCounter.asStateFlow()

        fun notifyPinConfirmed() {
            _pinEventsCounter.value = _pinEventsCounter.value + 1L
        }
    }
}
