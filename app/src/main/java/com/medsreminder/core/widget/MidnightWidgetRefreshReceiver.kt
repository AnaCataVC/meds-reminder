package com.medsreminder.core.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.time.LocalDate
import java.time.ZoneId

/**
 * Refreshes the widgets right after midnight. Widgets declare no update period and otherwise
 * only refresh on data changes, so without this a widget would keep showing yesterday's
 * "done" doses until the first write of the new day.
 */
class MidnightWidgetRefreshReceiver : BroadcastReceiver(), KoinComponent {

    private val widgetUpdater: WidgetUpdater by inject()

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Re-arms the next midnight as a side effect.
                widgetUpdater.notifyWidgetsChanged()
            } catch (e: Exception) {
                Log.e(TAG, "Midnight widget refresh failed", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "MidnightWidgetRefresh"
        private const val REQUEST_CODE = 300_000

        /** Idempotent: re-arming replaces the pending alarm. Inexact is fine for a display refresh. */
        fun schedule(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val nextMidnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault())
                .plusMinutes(1).toInstant().toEpochMilli()
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                REQUEST_CODE,
                Intent(context, MidnightWidgetRefreshReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextMidnight, pendingIntent)
        }
    }
}
