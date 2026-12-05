package com.medsreminder.ui.widget.action

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import com.medsreminder.R
import com.medsreminder.core.alarm.AlarmSettings
import com.medsreminder.data.local.dao.MedicationGroupDao
import com.medsreminder.domain.repository.MedicationScheduleRepository
import com.medsreminder.ui.widget.WidgetConstants
import com.medsreminder.ui.widget.WidgetUtils
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import com.medsreminder.utils.TimeFormat

/**
 * Background Glance action handling 1-tap snooze (the user's default interval) from home
 * screen widgets, through the same postpone rule as every other surface.
 */
class SnoozeActionCallback : ActionCallback, KoinComponent {

    private val scheduleRepository: MedicationScheduleRepository by inject()
    private val groupDao: MedicationGroupDao by inject()
    private val alarmSettings: AlarmSettings by inject()

    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val groupId = parameters[WidgetConstants.PARAM_GROUP_ID] ?: return
        val notificationId = parameters[WidgetConstants.PARAM_NOTIFICATION_ID]

        try {
            val groupName = groupDao.getGroupById(groupId)?.group?.name ?: context.getString(R.string.widget_ui_default_reminder_name)

            // The repository dismisses notifications itself, after reading whether the dose is ringing.
            val target = scheduleRepository.snoozeBy(groupId, alarmSettings.defaultSnoozeMinutes, notificationId)
                ?: return
            val formattedTime = TimeFormat.format(context, target.toLocalTime())
            showToast(context, context.getString(R.string.widget_ui_toast_snoozed, formattedTime, groupName))

            // Immediately force update safely on the specific widget instance clicked
            WidgetUtils.updateWidgetSafely(context, glanceId)
        } catch (e: Exception) {
            Log.e(TAG, "Error executing SnoozeActionCallback for groupId=$groupId", e)
            showToast(context, context.getString(R.string.widget_ui_toast_snooze_failed))
        }
    }

    private fun showToast(context: Context, message: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val TAG = "SnoozeAction"
    }
}
