package com.medsreminder.core.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.medsreminder.R
import com.medsreminder.core.notification.NotificationHelper
import com.medsreminder.data.local.dao.MedicationGroupDao
import com.medsreminder.domain.repository.MedicationScheduleRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.time.LocalDate

/**
 * Handles interactive actions clicked directly from standard Android notifications.
 */
class NotificationActionReceiver : BroadcastReceiver(), KoinComponent {

    private val scheduleRepository: MedicationScheduleRepository by inject()
    private val notificationHelper: NotificationHelper by inject()
    private val groupDao: MedicationGroupDao by inject()

    companion object {
        private const val TAG = "NotificationActionReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val groupId = intent.getLongExtra(NotificationHelper.EXTRA_GROUP_ID, -1L)
        val notificationId = intent.getIntExtra(NotificationHelper.EXTRA_NOTIFICATION_ID, -1)

        if (groupId == -1L) return

        // Immediately dismiss and silence audio on broadcast arrival before background dispatch
        if (action != NotificationHelper.ACTION_DISMISS_PRE_ALARM) {
            notificationHelper.cancelAllForGroup(groupId, notificationId)
        } else {
            notificationHelper.cancelNotification(notificationId)
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Resolve against the dose the notification was for, not the day it was tapped.
                val doseEpochDay = intent.getLongExtra(NotificationHelper.EXTRA_DOSE_EPOCH_DAY, Long.MIN_VALUE)
                val doseDate = if (doseEpochDay == Long.MIN_VALUE) LocalDate.now() else LocalDate.ofEpochDay(doseEpochDay)

                when (action) {
                    NotificationHelper.ACTION_CONFIRM -> {
                        scheduleRepository.confirmIntake(groupId, doseDate, notificationId)
                        // The tapped notification is gone, so the receipt carries the undo.
                        val groupName = groupDao.getGroupById(groupId)?.group?.name ?: context.getString(R.string.common_default_medication_name)
                        notificationHelper.showIntakeConfirmedNotification(groupId, groupName)
                    }

                    NotificationHelper.ACTION_UNDO_INTAKE -> {
                        scheduleRepository.undoIntake(groupId)
                    }

                    // The notification was dismissed above, so the ringing state is passed explicitly.
                    NotificationHelper.ACTION_SNOOZE_DEFAULT -> {
                        val minutes = intent.getIntExtra(
                            NotificationHelper.EXTRA_SNOOZE_MINUTES, NotificationHelper.LEGACY_SNOOZE_MINUTES
                        )
                        scheduleRepository.snoozeBy(groupId, minutes, notificationId, answeringRingingDose = true)
                    }

                    NotificationHelper.ACTION_SNOOZE_1H -> {
                        scheduleRepository.snoozeBy(groupId, 60, notificationId, answeringRingingDose = true)
                    }

                    NotificationHelper.ACTION_CANCEL_TODAY -> {
                        scheduleRepository.skipSchedule(groupId, doseDate, notificationId)
                    }

                    NotificationHelper.ACTION_DISMISS_PRE_ALARM -> {
                        notificationHelper.cancelNotification(notificationId)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error handling notification action $action for groupId=$groupId", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
