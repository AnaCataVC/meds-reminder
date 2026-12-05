package com.medsreminder.domain.repository

import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Domain repository contract for managing medication schedule states (confirm, snooze, skip, reactivate).
 * Centralizes database updates, notification dismissals, and alarm rescheduling.
 */
interface MedicationScheduleRepository {
    suspend fun confirmIntake(groupId: Long, date: LocalDate = LocalDate.now(), notificationId: Int? = null)

    /**
     * Confirms from a surface with no dose date of its own (schedule card, widget): resolves
     * the dose still open from a previous day if there is one, otherwise today's.
     */
    suspend fun confirmManualIntake(groupId: Long, notificationId: Int? = null)
    suspend fun confirmPartialIntake(
        groupId: Long,
        date: LocalDate = LocalDate.now(),
        takenMedicationIds: List<Long>,
        skippedMedicationIds: List<Long>,
        notificationId: Int? = null
    )
    suspend fun snoozeSchedule(groupId: Long, snoozeTriggerEpochMs: Long, notificationId: Int? = null)

    /**
     * Postpones by [minutes] with the one rule every surface shares (see
     * AndroidAlarmScheduler.snoozeTarget). [answeringRingingDose] is set by surfaces that only
     * exist while the dose rings (alarm screen, notification actions). Returns when it will ring,
     * or null if the group no longer exists.
     */
    suspend fun snoozeBy(
        groupId: Long,
        minutes: Int,
        notificationId: Int? = null,
        answeringRingingDose: Boolean = false
    ): LocalDateTime?
    suspend fun cancelSnooze(groupId: Long)
    suspend fun skipSchedule(groupId: Long, date: LocalDate = LocalDate.now(), notificationId: Int? = null)
    suspend fun reactivateSchedule(groupId: Long)
    suspend fun undoIntake(groupId: Long)
}
