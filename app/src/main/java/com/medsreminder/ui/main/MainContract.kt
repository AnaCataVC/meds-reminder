package com.medsreminder.ui.main

import com.medsreminder.core.alarm.AlarmSettings
import com.medsreminder.data.local.entity.MedicationEntity
import com.medsreminder.data.local.entity.MedicationGroupWithMedications
import com.medsreminder.data.local.entity.PersonEntity
import java.time.LocalDate
import java.time.LocalTime

/**
 * Main application UI state holding observable data across all navigation tabs.
 */
data class MainUiState(
    val isLoading: Boolean = false,
    val persons: List<PersonEntity> = emptyList(),
    val selectedPersonId: Long? = null, // null = View all persons
    val groupsWithMedications: List<MedicationGroupWithMedications> = emptyList(),
    val catalogMedications: List<MedicationEntity> = emptyList(),
    val medicationSearchQuery: String = "",
    val hasExactAlarmPermission: Boolean = true,
    val hasNotificationPermission: Boolean = true,
    val canUseFullScreenIntent: Boolean = true,
    val ringTimeoutMinutes: Int = AlarmSettings.DEFAULT_RING_TIMEOUT_MINUTES,
    val defaultSnoozeMinutes: Int = AlarmSettings.DEFAULT_SNOOZE_MINUTES,
    val isIndividualMedConfirmationEnabled: Boolean = AlarmSettings.DEFAULT_INDIVIDUAL_MED_CONFIRMATION,
    val userMessage: String? = null
)

/**
 * User intents / actions processed by the ViewModel.
 */
sealed interface MainUiIntent {
    // Person Actions
    data class SelectPerson(val personId: Long?) : MainUiIntent
    data class SavePerson(
        val id: Long = 0,
        val name: String,
        val colorHex: String,
        val ringtoneUriString: String? = null
    ) : MainUiIntent
    data class DeletePerson(val person: PersonEntity) : MainUiIntent
    data class SuspendPerson(val personId: Long, val hours: Int?, val untilEndOfDay: Boolean = false) : MainUiIntent
    data class ResumePerson(val personId: Long) : MainUiIntent

    // Medication Actions
    data class SaveMedication(
        val id: Long = 0,
        val name: String,
        val dosage: String?,
        val description: String?,
        val daysOfWeekMask: Int = 127,
        val cycleActiveDays: Int = 0,
        val cycleRestDays: Int = 0,
        val cycleStartDate: LocalDate? = null
    ) : MainUiIntent
    data class DeleteMedication(val medication: MedicationEntity) : MainUiIntent
    data class SearchMedications(val query: String) : MainUiIntent

    // Group & Schedule Actions
    data class ToggleGroupActive(val groupId: Long, val isActive: Boolean) : MainUiIntent
    data class ConfirmIntakeToday(val groupId: Long) : MainUiIntent
    data class UndoIntake(val groupId: Long) : MainUiIntent
    data class ReactivateSchedule(val groupId: Long) : MainUiIntent
    data class SnoozeGroup(val groupId: Long, val minutes: Int) : MainUiIntent
    data class CancelSnooze(val groupId: Long) : MainUiIntent
    data class SaveGroup(
        val groupId: Long = 0,
        val personId: Long,
        val name: String,
        val scheduledTime: LocalTime,
        val ringtoneUriString: String?,
        val medicationIds: List<Long>,
        val advanceNoticeMinutes: Int = 15
    ) : MainUiIntent
    data class DeleteGroup(val groupId: Long) : MainUiIntent
    data class TestAlarm(val groupId: Long) : MainUiIntent

    // Backup & Diagnostic Actions
    data class ExportBackup(val uri: android.net.Uri) : MainUiIntent
    data class ImportBackup(val uri: android.net.Uri) : MainUiIntent
    data object RefreshPermissions : MainUiIntent
    data class SetRingTimeout(val minutes: Int) : MainUiIntent
    data class SetDefaultSnoozeMinutes(val minutes: Int) : MainUiIntent
    data class ToggleIndividualMedConfirmation(val isEnabled: Boolean) : MainUiIntent
    data object ClearMessage : MainUiIntent
}

/**
 * One-shot side effects emitted to the UI (e.g. snackbars, toasts).
 */
sealed interface MainSideEffect {
    data class ShowSnackbar(
        val message: String,
        val actionLabel: String? = null,
        val onActionIntent: MainUiIntent? = null
    ) : MainSideEffect
    data object RequestExactAlarmPermission : MainSideEffect
    data object NavigateBack : MainSideEffect
}
