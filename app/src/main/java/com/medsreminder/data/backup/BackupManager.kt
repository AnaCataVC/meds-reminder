package com.medsreminder.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.medsreminder.core.alarm.AndroidAlarmScheduler
import com.medsreminder.data.backup.model.BackupEnvelope
import com.medsreminder.data.backup.model.BackupPayload
import com.medsreminder.data.backup.model.MedicationDto
import com.medsreminder.data.backup.model.MedicationGroupDto
import com.medsreminder.data.backup.model.PersonDto
import com.medsreminder.data.local.AppDatabase
import com.medsreminder.data.local.entity.MedicationEntity
import com.medsreminder.data.local.entity.MedicationGroupEntity
import com.medsreminder.data.local.entity.PersonEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.InputStreamReader
import java.time.LocalDate
import java.time.LocalTime

/**
 * Handles JSON serialization and restoration of local database content using Storage Access Framework (SAF) URIs.
 */
class BackupManager(
    private val context: Context,
    private val database: AppDatabase,
    private val alarmScheduler: AndroidAlarmScheduler
) {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /**
     * Serializes all persons, medications, and groups to a versioned JSON document at the specified SAF URI.
     */
    suspend fun exportBackup(uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val personDao = database.personDao()
            val medicationDao = database.medicationDao()
            val groupDao = database.medicationGroupDao()

            val persons = personDao.getAllPersons().first().map {
                PersonDto(
                    id = it.id,
                    name = it.name,
                    colorHex = it.colorHex,
                    ringtoneUriString = it.ringtoneUriString,
                    createdAtEpochMs = it.createdAtEpochMs,
                    suspendedUntilEpochMs = it.suspendedUntilEpochMs
                )
            }

            val medications = medicationDao.getAllMedications().first().map {
                MedicationDto(
                    id = it.id,
                    name = it.name,
                    dosage = it.dosage,
                    description = it.description,
                    daysOfWeekMask = it.daysOfWeekMask,
                    cycleActiveDays = it.cycleActiveDays,
                    cycleRestDays = it.cycleRestDays,
                    cycleStartDate = it.cycleStartDate?.toString()
                )
            }

            val groups = groupDao.getAllGroupsWithMedications().first().map { item ->
                item.group.toBackupDto(item.medications.map { it.id })
            }

            val envelope = BackupEnvelope(
                exportTimestampEpochMs = System.currentTimeMillis(),
                payload = BackupPayload(
                    persons = persons,
                    medications = medications,
                    medicationGroups = groups
                )
            )

            val jsonContent = json.encodeToString(envelope)
            context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                outputStream.write(jsonContent.toByteArray(Charsets.UTF_8))
                outputStream.flush()
            } ?: error("Failed to open output stream for given URI.")
        }
    }

    /**
     * Parses and atomically imports persons, medications, and groups from a JSON document at the specified SAF URI.
     */
    suspend fun importBackup(uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val jsonContent = context.contentResolver.openInputStream(uri)?.use { inputStream ->
                BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).readText()
            } ?: error("Failed to open input stream for given URI.")

            val envelope = json.decodeFromString<BackupEnvelope>(jsonContent)
            if (envelope.schemaVersion > BackupEnvelope.CURRENT_SCHEMA_VERSION) {
                error("Unsupported backup schema version: ${envelope.schemaVersion}")
            }

            database.withTransaction {
                val personDao = database.personDao()
                val medicationDao = database.medicationDao()
                val groupDao = database.medicationGroupDao()

                // Insert Persons
                for (pDto in envelope.payload.persons) {
                    personDao.upsertPerson(
                        PersonEntity(
                            id = pDto.id,
                            name = pDto.name,
                            colorHex = pDto.colorHex,
                            ringtoneUriString = pDto.ringtoneUriString,
                            createdAtEpochMs = pDto.createdAtEpochMs ?: System.currentTimeMillis(),
                            suspendedUntilEpochMs = pDto.suspendedUntilEpochMs
                        )
                    )
                }

                // Map legacy group schedules if restoring from an older backup format
                val legacyGroupScheduleByMedId = mutableMapOf<Long, Pair<Int?, Triple<Int, Int, String?>?>>()
                for (gDto in envelope.payload.medicationGroups) {
                    val groupMask = gDto.daysOfWeekMask
                    val groupCycle = if ((gDto.cycleActiveDays ?: 0) > 0) {
                        Triple(gDto.cycleActiveDays ?: 0, gDto.cycleRestDays ?: 0, gDto.cycleStartDate)
                    } else null
                    if (groupMask != null || groupCycle != null) {
                        for (medId in gDto.medicationIds) {
                            legacyGroupScheduleByMedId[medId] = Pair(groupMask, groupCycle)
                        }
                    }
                }

                // Insert Medications
                for (mDto in envelope.payload.medications) {
                    val legacyInfo = legacyGroupScheduleByMedId[mDto.id]
                    val effectiveMask = if (mDto.daysOfWeekMask != 127) {
                        mDto.daysOfWeekMask
                    } else {
                        legacyInfo?.first ?: mDto.daysOfWeekMask
                    }
                    val effectiveCycleActive = if (mDto.cycleActiveDays != 0) {
                        mDto.cycleActiveDays
                    } else {
                        legacyInfo?.second?.first ?: mDto.cycleActiveDays
                    }
                    val effectiveCycleRest = if (mDto.cycleRestDays != 0) {
                        mDto.cycleRestDays
                    } else {
                        legacyInfo?.second?.second ?: mDto.cycleRestDays
                    }
                    val effectiveCycleStart = mDto.cycleStartDate ?: legacyInfo?.second?.third

                    medicationDao.upsertMedication(
                        MedicationEntity(
                            id = mDto.id,
                            name = mDto.name,
                            dosage = mDto.dosage,
                            description = mDto.description,
                            daysOfWeekMask = effectiveMask,
                            cycleActiveDays = effectiveCycleActive,
                            cycleRestDays = effectiveCycleRest,
                            cycleStartDate = effectiveCycleStart?.let(LocalDate::parse)
                        )
                    )
                }

                // Insert Groups and cross references
                for (gDto in envelope.payload.medicationGroups) {
                    // The backup carries no day state; restoring over an existing group must not
                    // forget that today's dose was already taken, skipped or snoozed, or it rings again.
                    val existing = groupDao.getGroupById(gDto.id)?.group
                    val restored = gDto.toEntity().let { entity ->
                        existing?.let {
                            entity.copy(
                                lastTakenDate = it.lastTakenDate,
                                lastSkippedDate = it.lastSkippedDate,
                                snoozeUntilEpochMs = it.snoozeUntilEpochMs
                            )
                        } ?: entity
                    }
                    groupDao.saveGroupWithMedicationIds(
                        group = restored,
                        medicationIds = gDto.medicationIds
                    )
                }
            }

            // Reschedule all active alarms in system
            alarmScheduler.rescheduleAllActive()
        }
    }
}

internal fun MedicationGroupEntity.toBackupDto(medicationIds: List<Long>) = MedicationGroupDto(
    id = id,
    personId = personId,
    name = name,
    scheduledTime = scheduledTime.toString(),
    ringtoneUriString = ringtoneUriString,
    isActive = isActive,
    advanceNoticeMinutes = advanceNoticeMinutes,
    medicationIds = medicationIds
)

internal fun MedicationGroupDto.toEntity() = MedicationGroupEntity(
    id = id,
    personId = personId,
    name = name,
    scheduledTime = LocalTime.parse(scheduledTime),
    ringtoneUriString = ringtoneUriString,
    isActive = isActive,
    advanceNoticeMinutes = advanceNoticeMinutes
)
