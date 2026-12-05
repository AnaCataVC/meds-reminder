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
import com.medsreminder.core.notification.NotificationHelper
import com.medsreminder.data.local.dao.MedicationGroupDao
import com.medsreminder.domain.repository.MedicationScheduleRepository
import com.medsreminder.ui.widget.WidgetConstants
import com.medsreminder.ui.widget.WidgetUtils
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Background Glance action handling 1-tap intake confirmation from home screen widgets.
 * Delivers immediate visual Toast feedback and forces instant widget state refresh.
 */
class ConfirmIntakeActionCallback : ActionCallback, KoinComponent {

    private val scheduleRepository: MedicationScheduleRepository by inject()
    private val groupDao: MedicationGroupDao by inject()
    private val notificationHelper: NotificationHelper by inject()

    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val groupId = parameters[WidgetConstants.PARAM_GROUP_ID] ?: return
        val notificationId = parameters[WidgetConstants.PARAM_NOTIFICATION_ID]

        try {
            // Retrieve group information for clear feedback
            val groupWithMeds = groupDao.getGroupById(groupId)
            val groupName = groupWithMeds?.group?.name ?: context.getString(R.string.widget_ui_default_group_name)

            // The repository dismisses notifications and audio itself, after reading whether the
            // dose notification is still up (that decides which day's dose this tap resolves).
            // It also refreshes every widget.
            scheduleRepository.confirmManualIntake(groupId, notificationId)
            // Only after the write: a failed save must not have shown a confirmation.
            showToast(context, context.getString(R.string.widget_ui_toast_confirmed, groupName))
            // A toast can't carry an action; the receipt notification is where undo lives.
            notificationHelper.showIntakeConfirmedNotification(groupId, groupName)

            // Immediately force update safely on the specific widget instance clicked
            WidgetUtils.updateWidgetSafely(context, glanceId)
        } catch (e: Exception) {
            Log.e(TAG, "Error executing ConfirmIntakeActionCallback for groupId=$groupId", e)
            showToast(context, context.getString(R.string.widget_ui_toast_confirm_failed))
        }
    }

    private fun showToast(context: Context, message: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val TAG = "ConfirmIntakeAction"
    }
}
