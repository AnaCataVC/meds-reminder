package com.medsreminder.ui.main

import android.app.AlarmManager
import android.content.Context
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.medsreminder.core.alarm.AlarmSettings
import com.medsreminder.core.alarm.AndroidAlarmScheduler
import com.medsreminder.core.notification.NotificationHelper
import com.medsreminder.data.backup.BackupManager
import com.medsreminder.data.local.dao.MedicationDao
import com.medsreminder.data.local.dao.MedicationGroupDao
import com.medsreminder.data.local.dao.PersonDao
import com.medsreminder.data.local.entity.MedicationEntity
import com.medsreminder.data.local.entity.MedicationGroupEntity
import com.medsreminder.data.local.entity.PersonEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

import com.medsreminder.domain.repository.MedicationScheduleRepository
import com.medsreminder.core.widget.WidgetUpdater

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val context: Context,
    private val personDao: PersonDao,
    private val medicationDao: MedicationDao,
    private val groupDao: MedicationGroupDao,
    private val alarmScheduler: AndroidAlarmScheduler,
    private val notificationHelper: NotificationHelper,
    private val backupManager: BackupManager,
    private val scheduleRepository: MedicationScheduleRepository,
    private val alarmSettings: AlarmSettings,
    private val widgetUpdater: WidgetUpdater? = null
) : ViewModel() {

    private val _selectedPersonId = MutableStateFlow<Long?>(null)
    private val _medicationSearchQuery = MutableStateFlow("")
    private val _userMessage = MutableStateFlow<String?>(null)
    private val _hasExactAlarmPermission = MutableStateFlow(checkExactAlarmPermissionInternal())
    private val _canUseFullScreenIntent = MutableStateFlow(notificationHelper.canUseFullScreenIntent())
    private val _ringTimeoutMinutes = MutableStateFlow(alarmSettings.ringTimeoutMinutes)
    private val _defaultSnoozeMinutes = MutableStateFlow(alarmSettings.defaultSnoozeMinutes)
    private val _isIndividualMedConfirmationEnabled = MutableStateFlow(alarmSettings.isIndividualMedicationConfirmationEnabled)

    private val _sideEffects = Channel<MainSideEffect>(Channel.BUFFERED)
    val sideEffects = _sideEffects.receiveAsFlow()

    private val _medicationsFlow = _medicationSearchQuery.flatMapLatest { query ->
        if (query.isBlank()) {
            medicationDao.getAllMedications()
        } else {
            medicationDao.searchMedications(query)
        }
    }

    private val _dataFlow = combine(
        personDao.getAllPersons(),
        _selectedPersonId,
        _medicationsFlow,
        _medicationSearchQuery,
        _userMessage
    ) { persons, selectedId, meds, search, message ->
        Tuple5(persons, selectedId, meds, search, message)
    }

    private val _settingsFlow = combine(
        _ringTimeoutMinutes,
        _defaultSnoozeMinutes,
        _isIndividualMedConfirmationEnabled
    ) { ringTimeout, defaultSnooze, isIndividualMedEnabled ->
        Triple(ringTimeout, defaultSnooze, isIndividualMedEnabled)
    }

    val uiState: StateFlow<MainUiState> = combine(
        _dataFlow,
        _hasExactAlarmPermission,
        _canUseFullScreenIntent,
        _settingsFlow
    ) { (persons, selectedId, meds, search, message), hasPermission, canUseFullScreen, (ringTimeout, defaultSnooze, isIndividualMedEnabled) ->
        val groupsFlow = if (selectedId == null) {
            groupDao.getAllGroupsWithMedications()
        } else {
            groupDao.getGroupsForPerson(selectedId)
        }

        groupsFlow.map { groups ->
            MainUiState(
                isLoading = false,
                persons = persons,
                selectedPersonId = selectedId,
                groupsWithMedications = groups,
                catalogMedications = meds,
                medicationSearchQuery = search,
                hasExactAlarmPermission = hasPermission,
                canUseFullScreenIntent = canUseFullScreen,
                ringTimeoutMinutes = ringTimeout,
                defaultSnoozeMinutes = defaultSnooze,
                isIndividualMedConfirmationEnabled = isIndividualMedEnabled,
                userMessage = message
            )
        }
    }.flatMapLatest { it }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState(isLoading = true)
    )

    fun onIntent(intent: MainUiIntent) {
        when (intent) {
            is MainUiIntent.SelectPerson -> _selectedPersonId.value = intent.personId
            is MainUiIntent.SavePerson -> savePerson(intent)
            is MainUiIntent.DeletePerson -> deletePerson(intent.person)
            is MainUiIntent.SuspendPerson -> suspendPerson(intent.personId, intent.hours, intent.untilEndOfDay)
            is MainUiIntent.ResumePerson -> resumePerson(intent.personId)

            is MainUiIntent.SaveMedication -> saveMedication(
                intent.id,
                intent.name,
                intent.dosage,
                intent.description,
                intent.daysOfWeekMask,
                intent.cycleActiveDays,
                intent.cycleRestDays,
                intent.cycleStartDate
            )
            is MainUiIntent.DeleteMedication -> deleteMedication(intent.medication)
            is MainUiIntent.SearchMedications -> _medicationSearchQuery.value = intent.query

            is MainUiIntent.ToggleGroupActive -> toggleGroupActive(intent.groupId, intent.isActive)
            is MainUiIntent.ConfirmIntakeToday -> confirmIntakeToday(intent.groupId)
            is MainUiIntent.UndoIntake -> undoIntake(intent.groupId)
            is MainUiIntent.ReactivateSchedule -> reactivateSchedule(intent.groupId)
            is MainUiIntent.SnoozeGroup -> snoozeGroup(intent.groupId, intent.minutes)
            is MainUiIntent.CancelSnooze -> cancelSnooze(intent.groupId)
            is MainUiIntent.SaveGroup -> saveGroup(intent)
            is MainUiIntent.DeleteGroup -> deleteGroup(intent.groupId)
            is MainUiIntent.TestAlarm -> testAlarmNow(intent.groupId)

            is MainUiIntent.ExportBackup -> exportBackup(intent.uri)
            is MainUiIntent.ImportBackup -> importBackup(intent.uri)
            is MainUiIntent.RefreshPermissions -> checkExactAlarmPermission()
            is MainUiIntent.SetRingTimeout -> {
                alarmSettings.ringTimeoutMinutes = intent.minutes
                _ringTimeoutMinutes.value = intent.minutes
            }
            is MainUiIntent.SetDefaultSnoozeMinutes -> {
                alarmSettings.defaultSnoozeMinutes = intent.minutes
                _defaultSnoozeMinutes.value = intent.minutes
            }
            is MainUiIntent.ToggleIndividualMedConfirmation -> {
                alarmSettings.isIndividualMedicationConfirmationEnabled = intent.isEnabled
                _isIndividualMedConfirmationEnabled.value = intent.isEnabled
            }
            is MainUiIntent.ClearMessage -> _userMessage.value = null
        }
    }

    private fun suspendPerson(personId: Long, hours: Int?, untilEndOfDay: Boolean) {
        viewModelScope.launch {
            val untilEpochMs = if (untilEndOfDay) {
                java.time.LocalDate.now().atTime(java.time.LocalTime.MAX)
                    .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            } else if (hours != null) {
                System.currentTimeMillis() + (hours * 3600 * 1000L)
            } else {
                null
            }

            personDao.setSuspendedUntil(personId, untilEpochMs)
            // Queued alarms are skipped by AlarmReceiver while suspended; only what is
            // already on screen needs dismissing.
            forEachGroupOfPerson(personId) { group ->
                notificationHelper.cancelAllForGroup(group.id)
                alarmScheduler.cancelRingTimeout(group.id)
            }
            val durationLabel = if (untilEndOfDay) "el resto del día" else "${hours}h"
            _sideEffects.send(MainSideEffect.ShowSnackbar("Alarmas pausadas por $durationLabel"))
            widgetUpdater?.notifyWidgetsChanged()
        }
    }

    private fun resumePerson(personId: Long) {
        viewModelScope.launch {
            personDao.setSuspendedUntil(personId, null)
            alarmScheduler.rescheduleAllActive()
            _sideEffects.send(MainSideEffect.ShowSnackbar("Alarmas reanudadas"))
            widgetUpdater?.notifyWidgetsChanged()
        }
    }

    private fun savePerson(intent: MainUiIntent.SavePerson) {
        viewModelScope.launch {
            val name = intent.name.trim()
            if (name.isBlank()) {
                _sideEffects.send(MainSideEffect.ShowSnackbar("El nombre no puede estar vacío"))
                return@launch
            }
            // Copy the stored row so an edit keeps fields the sheet doesn't show (suspension, creation date).
            val existing = if (intent.id != 0L) personDao.getPersonByIdSync(intent.id) else null
            val person = existing?.copy(name = name, colorHex = intent.colorHex, ringtoneUriString = intent.ringtoneUriString)
                ?: PersonEntity(name = name, colorHex = intent.colorHex, ringtoneUriString = intent.ringtoneUriString)
            personDao.upsertPerson(person)
            _sideEffects.send(MainSideEffect.ShowSnackbar("Perfil guardado: $name"))
            widgetUpdater?.notifyWidgetsChanged()
        }
    }

    private suspend fun forEachGroupOfPerson(personId: Long, action: (MedicationGroupEntity) -> Unit) {
        groupDao.getGroupsForPerson(personId).first().forEach { action(it.group) }
    }

    private fun deletePerson(person: PersonEntity) {
        viewModelScope.launch {
            // CASCADE removes the groups from Room but not their system alarms and notifications.
            forEachGroupOfPerson(person.id) { group ->
                alarmScheduler.cancel(group)
                alarmScheduler.cancelRingTimeout(group.id)
                notificationHelper.cancelAllForGroup(group.id)
            }
            personDao.deletePerson(person)
            if (_selectedPersonId.value == person.id) {
                _selectedPersonId.value = null
            }
            // Reschedule remaining alarms
            alarmScheduler.rescheduleAllActive()
            _sideEffects.send(MainSideEffect.ShowSnackbar("Perfil eliminado: ${person.name}"))
            widgetUpdater?.notifyWidgetsChanged()
        }
    }

    private fun saveMedication(
        id: Long,
        name: String,
        dosage: String?,
        description: String?,
        daysOfWeekMask: Int,
        cycleActiveDays: Int,
        cycleRestDays: Int,
        cycleStartDate: LocalDate?
    ) {
        viewModelScope.launch {
            if (name.isBlank()) {
                _sideEffects.send(MainSideEffect.ShowSnackbar("El nombre del medicamento es requerido"))
                return@launch
            }
            medicationDao.upsertMedication(
                MedicationEntity(
                    id = id,
                    name = name.trim(),
                    dosage = dosage?.trim()?.takeIf { it.isNotEmpty() },
                    description = description?.trim()?.takeIf { it.isNotEmpty() },
                    daysOfWeekMask = daysOfWeekMask,
                    cycleActiveDays = cycleActiveDays,
                    cycleRestDays = cycleRestDays,
                    cycleStartDate = cycleStartDate
                )
            )
            alarmScheduler.rescheduleAllActive()
            _sideEffects.send(MainSideEffect.ShowSnackbar("Medicamento guardado: $name"))
            widgetUpdater?.notifyWidgetsChanged()
        }
    }

    private fun deleteMedication(medication: MedicationEntity) {
        viewModelScope.launch {
            medicationDao.deleteMedication(medication)
            alarmScheduler.rescheduleAllActive()
            _sideEffects.send(MainSideEffect.ShowSnackbar("Medicamento eliminado: ${medication.name}"))
            widgetUpdater?.notifyWidgetsChanged()
        }
    }

    private fun saveGroup(intent: MainUiIntent.SaveGroup) {
        viewModelScope.launch {
            if (intent.name.isBlank()) {
                _sideEffects.send(MainSideEffect.ShowSnackbar("Por favor ingresa un nombre para el horario"))
                return@launch
            }
            if (intent.personId == 0L) {
                _sideEffects.send(MainSideEffect.ShowSnackbar("Debes asignar este horario a una persona"))
                return@launch
            }

            // Start from the stored row so an edit keeps today's taken/snooze state.
            val existing = if (intent.groupId != 0L) groupDao.getGroupById(intent.groupId)?.group else null
            val group = (existing ?: MedicationGroupEntity(personId = intent.personId, name = "", scheduledTime = intent.scheduledTime)).copy(
                personId = intent.personId,
                name = intent.name.trim(),
                scheduledTime = intent.scheduledTime,
                ringtoneUriString = intent.ringtoneUriString,
                isActive = true,
                advanceNoticeMinutes = intent.advanceNoticeMinutes
            )

            val savedId = groupDao.saveGroupWithMedicationIds(group, intent.medicationIds)
            val updatedGroupWithMeds = groupDao.getGroupById(savedId)
            if (updatedGroupWithMeds != null) {
                alarmScheduler.schedule(updatedGroupWithMeds.group, updatedGroupWithMeds.medications)
            }

            _sideEffects.send(MainSideEffect.ShowSnackbar("Horario programado: ${group.name}"))
            _sideEffects.send(MainSideEffect.NavigateBack)
            widgetUpdater?.notifyWidgetsChanged()
        }
    }

    private fun deleteGroup(groupId: Long) {
        viewModelScope.launch {
            val groupWithMeds = groupDao.getGroupById(groupId) ?: return@launch
            alarmScheduler.cancel(groupWithMeds.group)
            groupDao.deleteGroup(groupWithMeds.group)
            _sideEffects.send(MainSideEffect.ShowSnackbar("Horario eliminado"))
            _sideEffects.send(MainSideEffect.NavigateBack)
            widgetUpdater?.notifyWidgetsChanged()
        }
    }

    private fun toggleGroupActive(groupId: Long, isActive: Boolean) {
        viewModelScope.launch {
            val groupWithMeds = groupDao.getGroupById(groupId) ?: return@launch
            val updated = groupWithMeds.group.copy(isActive = isActive)
            groupDao.updateGroup(updated)
            if (isActive) {
                alarmScheduler.schedule(updated, groupWithMeds.medications)
                _sideEffects.send(MainSideEffect.ShowSnackbar("Alarma activada"))
            } else {
                alarmScheduler.cancel(updated)
                _sideEffects.send(MainSideEffect.ShowSnackbar("Alarma pausada"))
            }
            widgetUpdater?.notifyWidgetsChanged()
        }
    }

    private fun confirmIntakeToday(groupId: Long) {
        viewModelScope.launch {
            val today = LocalDate.now()
            scheduleRepository.confirmIntake(groupId, today)
            _sideEffects.send(
                MainSideEffect.ShowSnackbar(
                    message = "¡Toma confirmada para hoy!",
                    actionLabel = "Deshacer",
                    onActionIntent = MainUiIntent.UndoIntake(groupId)
                )
            )
        }
    }

    private fun undoIntake(groupId: Long) {
        viewModelScope.launch {
            scheduleRepository.undoIntake(groupId)
            _sideEffects.send(MainSideEffect.ShowSnackbar("Toma desmarcada para hoy"))
        }
    }

    private fun reactivateSchedule(groupId: Long) {
        viewModelScope.launch {
            scheduleRepository.reactivateSchedule(groupId)
            _sideEffects.send(MainSideEffect.ShowSnackbar("Alarma reactivada para hoy"))
        }
    }

    private fun snoozeGroup(groupId: Long, minutes: Int) {
        viewModelScope.launch {
            val groupWithMeds = groupDao.getGroupById(groupId)
            val now = LocalDateTime.now()
            val today = LocalDate.now()
            val baseDateTime = groupWithMeds?.let {
                val currentSnooze = it.group.snoozeUntilEpochMs?.takeIf { epoch -> epoch > System.currentTimeMillis() }
                if (currentSnooze != null) {
                    Instant.ofEpochMilli(currentSnooze).atZone(ZoneId.systemDefault()).toLocalDateTime()
                } else {
                    it.group.scheduledTime.atDate(today)
                }
            } ?: now

            val targetDateTime = baseDateTime.plusMinutes(minutes.toLong())
            val finalDateTime = if (targetDateTime.isBefore(now)) {
                now.plusMinutes(minutes.toLong())
            } else {
                targetDateTime
            }

            val isCumulative = groupWithMeds?.group?.snoozeUntilEpochMs?.let { it > System.currentTimeMillis() } == true
            val triggerEpoch = finalDateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            scheduleRepository.snoozeSchedule(groupId, triggerEpoch)
            val formattedTime = finalDateTime.toLocalTime().format(DateTimeFormatter.ofPattern("hh:mm a"))
            val message = if (isCumulative) {
                "Pospuesto para las $formattedTime (+$minutes min adicionales)"
            } else {
                "Pospuesto para las $formattedTime"
            }
            _sideEffects.send(MainSideEffect.ShowSnackbar(message))
        }
    }

    private fun cancelSnooze(groupId: Long) {
        viewModelScope.launch {
            scheduleRepository.cancelSnooze(groupId)
            _sideEffects.send(MainSideEffect.ShowSnackbar("Posposición cancelada. Horario restablecido."))
        }
    }

    private fun testAlarmNow(groupId: Long) {
        viewModelScope.launch {
            val groupWithMeds = groupDao.getGroupById(groupId)
            if (groupWithMeds != null) {
                val person = personDao.getPersonByIdSync(groupWithMeds.group.personId)
                notificationHelper.showMedicationNotification(
                    groupWithMeds = groupWithMeds,
                    personName = person?.name ?: "Usuario",
                    ringtoneUriString = groupWithMeds.group.ringtoneUriString ?: person?.ringtoneUriString,
                    doseDate = LocalDate.now()
                )
                _sideEffects.send(MainSideEffect.ShowSnackbar("🔔 Alarma de prueba activada"))
            }
        }
    }

    private fun exportBackup(uri: android.net.Uri) {
        viewModelScope.launch {
            backupManager.exportBackup(uri)
                .onSuccess {
                    _sideEffects.send(MainSideEffect.ShowSnackbar("✅ Respaldo exportado exitosamente"))
                }
                .onFailure {
                    _sideEffects.send(MainSideEffect.ShowSnackbar("❌ Error al exportar respaldo: ${it.message}"))
                }
        }
    }

    private fun importBackup(uri: android.net.Uri) {
        viewModelScope.launch {
            backupManager.importBackup(uri)
                .onSuccess {
                    _sideEffects.send(MainSideEffect.ShowSnackbar("✅ Respaldo restaurado exitosamente"))
                }
                .onFailure {
                    _sideEffects.send(MainSideEffect.ShowSnackbar("❌ Error al restaurar respaldo: ${it.message}"))
                }
        }
    }

    fun checkExactAlarmPermission(): Boolean {
        val granted = checkExactAlarmPermissionInternal()
        _hasExactAlarmPermission.value = granted
        _canUseFullScreenIntent.value = notificationHelper.canUseFullScreenIntent()
        return granted
    }

    /** Re-queues every alarm; covers force-stops and permission changes that dropped them. */
    fun onAppResumed() {
        checkExactAlarmPermission()
        viewModelScope.launch { alarmScheduler.rescheduleAllActive() }
    }

    private fun checkExactAlarmPermissionInternal(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }
}

private data class Tuple5<T1, T2, T3, T4, T5>(
    val a: T1,
    val b: T2,
    val c: T3,
    val d: T4,
    val e: T5
)
