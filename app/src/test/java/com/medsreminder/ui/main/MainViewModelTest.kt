package com.medsreminder.ui.main

import android.content.Context
import app.cash.turbine.test
import com.medsreminder.core.alarm.AlarmSettings
import com.medsreminder.core.alarm.AndroidAlarmScheduler
import com.medsreminder.core.notification.NotificationHelper
import com.medsreminder.data.backup.BackupManager
import com.medsreminder.data.local.dao.MedicationDao
import com.medsreminder.data.local.dao.MedicationGroupDao
import com.medsreminder.data.local.dao.PersonDao
import com.medsreminder.data.local.entity.MedicationGroupEntity
import com.medsreminder.data.local.entity.MedicationGroupWithMedications
import com.medsreminder.data.local.entity.PersonEntity
import com.medsreminder.domain.repository.MedicationScheduleRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val mockContext = mockk<Context>(relaxed = true)
    private val mockPersonDao = mockk<PersonDao>(relaxed = true)
    private val mockMedicationDao = mockk<MedicationDao>(relaxed = true)
    private val mockGroupDao = mockk<MedicationGroupDao>(relaxed = true)
    private val mockAlarmScheduler = mockk<AndroidAlarmScheduler>(relaxed = true)
    private val mockNotificationHelper = mockk<NotificationHelper>(relaxed = true)
    private val mockBackupManager = mockk<BackupManager>(relaxed = true)
    private val mockScheduleRepository = mockk<MedicationScheduleRepository>(relaxed = true)
    private val mockAlarmSettings = mockk<AlarmSettings>(relaxed = true)

    private lateinit var viewModel: MainViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

        every { mockPersonDao.getAllPersons() } returns flowOf(
            listOf(PersonEntity(id = 1, name = "Ana", colorHex = "#FF0000"))
        )
        every { mockMedicationDao.getAllMedications() } returns flowOf(emptyList())
        every { mockGroupDao.getAllGroupsWithMedications() } returns flowOf(emptyList())
        every { mockGroupDao.getGroupsForPerson(any()) } returns flowOf(emptyList())

        every { mockAlarmSettings.ringTimeoutMinutes } returns 5
        every { mockAlarmSettings.defaultSnoozeMinutes } returns 10

        viewModel = MainViewModel(
            context = mockContext,
            personDao = mockPersonDao,
            medicationDao = mockMedicationDao,
            groupDao = mockGroupDao,
            alarmScheduler = mockAlarmScheduler,
            notificationHelper = mockNotificationHelper,
            backupManager = mockBackupManager,
            scheduleRepository = mockScheduleRepository,
            alarmSettings = mockAlarmSettings
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `uiState emits initial loaded state with persons`() = runTest {
        viewModel.uiState.test {
            val item = awaitItem()
            testDispatcher.scheduler.advanceUntilIdle()
            val loadedItem = if (item.isLoading) awaitItem() else item

            assertEquals(1, loadedItem.persons.size)
            assertEquals("Ana", loadedItem.persons.first().name)
        }
    }

    @Test
    fun `confirm intake intent delegates to scheduleRepository`() = runTest {
        val today = LocalDate.now()
        viewModel.onIntent(MainUiIntent.ConfirmIntakeToday(groupId = 42L))
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify { mockScheduleRepository.confirmIntake(42L, today) }
    }

    @Test
    fun `snooze intent delegates to scheduleRepository with calculated future epoch based on scheduled time`() = runTest {
        val futureTime = LocalTime.of(23, 0)
        val group = MedicationGroupEntity(id = 42L, personId = 1L, name = "Noche", scheduledTime = futureTime)
        coEvery { mockGroupDao.getGroupById(42L) } returns MedicationGroupWithMedications(group, emptyList())

        val expectedTarget = futureTime.atDate(LocalDate.now()).plusMinutes(10)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        viewModel.onIntent(MainUiIntent.SnoozeGroup(groupId = 42L, minutes = 10))
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify {
            mockScheduleRepository.snoozeSchedule(
                eq(42L),
                eq(expectedTarget)
            )
        }
    }

    @Test
    fun `cancelSnooze intent delegates to scheduleRepository`() = runTest {
        viewModel.onIntent(MainUiIntent.CancelSnooze(groupId = 42L))
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify { mockScheduleRepository.cancelSnooze(42L) }
    }

    @Test
    fun `savePerson inserts when id is zero`() = runTest {
        viewModel.onIntent(MainUiIntent.SavePerson(id = 0L, name = "Carlos", colorHex = "#00FF00"))
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify {
            mockPersonDao.upsertPerson(match { it.name == "Carlos" && it.colorHex == "#00FF00" })
        }
    }

    @Test
    fun `savePerson on edit keeps suspension and stores ringtone`() = runTest {
        val stored = PersonEntity(id = 1, name = "Ana", colorHex = "#FF0000", suspendedUntilEpochMs = 123L)
        coEvery { mockPersonDao.getPersonByIdSync(1L) } returns stored

        viewModel.onIntent(
            MainUiIntent.SavePerson(id = 1L, name = "Ana", colorHex = "#FF0000", ringtoneUriString = "content://tone")
        )
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify {
            mockPersonDao.upsertPerson(match { it.suspendedUntilEpochMs == 123L && it.ringtoneUriString == "content://tone" })
        }
    }

    @Test
    fun `saveGroup on edit keeps lastTakenDate`() = runTest {
        val today = LocalDate.now()
        val stored = MedicationGroupEntity(
            id = 7, personId = 1, name = "Noche", scheduledTime = LocalTime.of(22, 0), lastTakenDate = today
        )
        coEvery { mockGroupDao.getGroupById(7L) } returns MedicationGroupWithMedications(stored, emptyList())
        coEvery { mockGroupDao.saveGroupWithMedicationIds(any(), any()) } returns 7L

        viewModel.onIntent(
            MainUiIntent.SaveGroup(
                groupId = 7, personId = 1, name = "Noche", scheduledTime = LocalTime.of(22, 30),
                ringtoneUriString = null, medicationIds = emptyList()
            )
        )
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify { mockGroupDao.saveGroupWithMedicationIds(match { it.lastTakenDate == today }, any()) }
    }

    @Test
    fun `saveMedication saves schedule and rest cycle and reschedules all active alarms`() = runTest {
        viewModel.onIntent(
            MainUiIntent.SaveMedication(
                id = 0L,
                name = "Ibuprofeno",
                dosage = "400mg",
                description = "Con comida",
                daysOfWeekMask = 31, // Mon-Fri
                cycleActiveDays = 21,
                cycleRestDays = 7,
                cycleStartDate = LocalDate.of(2026, 11, 1)
            )
        )
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify {
            mockMedicationDao.upsertMedication(
                match {
                    it.name == "Ibuprofeno" &&
                    it.dosage == "400mg" &&
                    it.description == "Con comida" &&
                    it.daysOfWeekMask == 31 &&
                    it.cycleActiveDays == 21 &&
                    it.cycleRestDays == 7 &&
                    it.cycleStartDate == LocalDate.of(2026, 11, 1)
                }
            )
        }
        coVerify { mockAlarmScheduler.rescheduleAllActive() }
    }

    @Test
    fun `deletePerson cancels alarms of its groups`() = runTest {
        val group = MedicationGroupEntity(id = 7, personId = 1, name = "Noche", scheduledTime = LocalTime.of(22, 0))
        every { mockGroupDao.getGroupsForPerson(1L) } returns flowOf(listOf(MedicationGroupWithMedications(group, emptyList())))

        viewModel.onIntent(MainUiIntent.DeletePerson(PersonEntity(id = 1, name = "Ana", colorHex = "#FF0000")))
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify { mockAlarmScheduler.cancel(group) }
        coVerify { mockNotificationHelper.cancelAllForGroup(7L) }
    }

    @Test
    fun `suspendPerson sets suspension timestamp in database`() = runTest {
        viewModel.onIntent(MainUiIntent.SuspendPerson(personId = 1L, hours = 2))
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify {
            mockPersonDao.setSuspendedUntil(1L, match { (it ?: 0L) > System.currentTimeMillis() })
        }
    }

    @Test
    fun `resumePerson clears suspension timestamp in database`() = runTest {
        viewModel.onIntent(MainUiIntent.ResumePerson(personId = 1L))
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify {
            mockPersonDao.setSuspendedUntil(1L, null)
        }
    }

    @Test
    fun `snooze intent accumulates over existing active future snooze time`() = runTest {
        val futureTime = LocalTime.of(20, 0)
        val initialSnoozeEpoch = System.currentTimeMillis() + (30 * 60 * 1000L)
        val group = MedicationGroupEntity(
            id = 42L,
            personId = 1L,
            name = "Noche",
            scheduledTime = futureTime,
            snoozeUntilEpochMs = initialSnoozeEpoch
        )
        coEvery { mockGroupDao.getGroupById(42L) } returns MedicationGroupWithMedications(group, emptyList())

        val expectedTarget = java.time.Instant.ofEpochMilli(initialSnoozeEpoch)
            .atZone(ZoneId.systemDefault())
            .toLocalDateTime()
            .plusMinutes(15)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

        viewModel.onIntent(MainUiIntent.SnoozeGroup(groupId = 42L, minutes = 15))
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify {
            mockScheduleRepository.snoozeSchedule(
                eq(42L),
                eq(expectedTarget)
            )
        }
    }

    @Test
    fun `setDefaultSnoozeMinutes intent updates settings and emits in uiState`() = runTest {
        viewModel.uiState.test {
            val initial = awaitItem()
            testDispatcher.scheduler.advanceUntilIdle()
            val loadedInitial = if (initial.isLoading) awaitItem() else initial
            assertEquals(10, loadedInitial.defaultSnoozeMinutes)

            viewModel.onIntent(MainUiIntent.SetDefaultSnoozeMinutes(15))
            testDispatcher.scheduler.advanceUntilIdle()

            io.mockk.verify { mockAlarmSettings.defaultSnoozeMinutes = 15 }

            val updated = awaitItem()
            assertEquals(15, updated.defaultSnoozeMinutes)
        }
    }

    @Test
    fun `confirmIntakeToday emits snackbar with Deshacer action pointing to UndoIntake`() = runTest {
        viewModel.sideEffects.test {
            viewModel.onIntent(MainUiIntent.ConfirmIntakeToday(groupId = 9L))
            testDispatcher.scheduler.advanceUntilIdle()

            coVerify(exactly = 1) { mockScheduleRepository.confirmIntake(9L, LocalDate.now()) }
            val effect = awaitItem() as MainSideEffect.ShowSnackbar
            assertEquals("Deshacer", effect.actionLabel)
            assertEquals(MainUiIntent.UndoIntake(9L), effect.onActionIntent)
        }
    }

    @Test
    fun `undoIntake intent delegates to repository and emits confirmation snackbar`() = runTest {
        viewModel.sideEffects.test {
            viewModel.onIntent(MainUiIntent.UndoIntake(groupId = 9L))
            testDispatcher.scheduler.advanceUntilIdle()

            coVerify(exactly = 1) { mockScheduleRepository.undoIntake(9L) }
            val effect = awaitItem() as MainSideEffect.ShowSnackbar
            assertEquals("Toma desmarcada para hoy", effect.message)
        }
    }
}
