package com.medsreminder.core.alarm

import com.medsreminder.data.local.dao.MedicationGroupDao
import com.medsreminder.data.local.entity.MedicationEntity
import com.medsreminder.data.local.entity.MedicationGroupEntity
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class AlarmCalculationTest {

    private val mockAlarmManager = mockk<android.app.AlarmManager>(relaxed = true)
    private val mockContext = mockk<android.content.Context>(relaxed = true) {
        io.mockk.every { getSystemService(android.content.Context.ALARM_SERVICE) } returns mockAlarmManager
    }
    private val mockGroupDao = mockk<MedicationGroupDao>(relaxed = true)
    private val scheduler = AndroidAlarmScheduler(mockContext, mockGroupDao)

    @Test
    fun `calculateNextTriggerTime schedules for same day if target time is in future`() {
        // Given reference time is 08:00 AM on Monday (2026-08-17)
        val referenceNow = LocalDateTime.of(2026, 8, 17, 8, 0)
        val targetTime = LocalTime.of(14, 30) // 02:30 PM
        val group = MedicationGroupEntity(
            id = 1,
            personId = 1,
            name = "Afternoon Dose",
            scheduledTime = targetTime
        )
        val med = MedicationEntity(id = 10, name = "Med", daysOfWeekMask = 127)

        val triggerEpoch = scheduler.calculateNextTriggerTime(group, listOf(med), referenceNow)
        val expectedEpoch = LocalDateTime.of(2026, 8, 17, 14, 30)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

        assertEquals(expectedEpoch, triggerEpoch)
    }

    @Test
    fun `calculateNextTriggerTime rolls over to tomorrow if target time already passed today`() {
        // Given reference time is 18:00 PM on Monday (2026-08-17)
        val referenceNow = LocalDateTime.of(2026, 8, 17, 18, 0)
        val targetTime = LocalTime.of(8, 0) // 08:00 AM
        val group = MedicationGroupEntity(
            id = 1,
            personId = 1,
            name = "Morning Dose",
            scheduledTime = targetTime
        )
        val med = MedicationEntity(id = 10, name = "Med", daysOfWeekMask = 127)

        val triggerEpoch = scheduler.calculateNextTriggerTime(group, listOf(med), referenceNow)
        val expectedEpoch = LocalDateTime.of(2026, 8, 18, 8, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

        assertEquals(expectedEpoch, triggerEpoch)
        assertTrue(triggerEpoch > referenceNow.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
    }

    @Test
    fun `pre-alarm offset calculation matches advance notice minutes`() {
        val referenceNow = LocalDateTime.of(2026, 8, 17, 8, 0)
        val targetTime = LocalTime.of(14, 0) // 02:00 PM
        val group = MedicationGroupEntity(
            id = 1,
            personId = 1,
            name = "Afternoon Dose",
            scheduledTime = targetTime,
            advanceNoticeMinutes = 15
        )
        val med = MedicationEntity(id = 10, name = "Med", daysOfWeekMask = 127)

        val triggerEpoch = scheduler.calculateNextTriggerTime(group, listOf(med), referenceNow)
        val preAlarmEpoch = triggerEpoch - (group.advanceNoticeMinutes * 60 * 1000L)

        val expectedPreAlarmEpoch = LocalDateTime.of(2026, 8, 17, 13, 45)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

        assertEquals(expectedPreAlarmEpoch, preAlarmEpoch)
    }

    @Test
    fun `calculateNextTriggerTime rolls over to tomorrow if medication was already taken today before scheduled time`() {
        // Reference time is 08:00 AM on Monday (2026-08-17), scheduled time is 14:00 (in the future today)
        val referenceNow = LocalDateTime.of(2026, 8, 17, 8, 0)
        val targetTime = LocalTime.of(14, 0) // 02:00 PM
        val group = MedicationGroupEntity(
            id = 1,
            personId = 1,
            name = "Afternoon Dose",
            scheduledTime = targetTime,
            lastTakenDate = LocalDate.of(2026, 8, 17) // Already taken today!
        )
        val med = MedicationEntity(id = 10, name = "Med", daysOfWeekMask = 127)

        val triggerEpoch = scheduler.calculateNextTriggerTime(group, listOf(med), referenceNow)
        val expectedEpoch = LocalDateTime.of(2026, 8, 18, 14, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

        assertEquals(expectedEpoch, triggerEpoch)
    }

    @Test
    fun `calculateNextTriggerTime respects medication dayOfWeek mask when taken today on selective days`() {
        // Reference time is Monday morning (2026-08-17). Med is only scheduled for Mon(1), Wed(4) -> mask = 5
        val referenceNow = LocalDateTime.of(2026, 8, 17, 9, 0)
        val targetTime = LocalTime.of(12, 0)
        val monWedMask = 1 or (1 shl (java.time.DayOfWeek.WEDNESDAY.value - 1))
        val group = MedicationGroupEntity(
            id = 2,
            personId = 1,
            name = "Mon-Wed Dose",
            scheduledTime = targetTime,
            lastTakenDate = LocalDate.of(2026, 8, 17) // Taken Monday early
        )
        val med = MedicationEntity(id = 10, name = "Mon-Wed Med", daysOfWeekMask = monWedMask)

        val triggerEpoch = scheduler.calculateNextTriggerTime(group, listOf(med), referenceNow)
        // Next occurrence should be Wednesday (2026-08-19 12:00)
        val expectedEpoch = LocalDateTime.of(2026, 8, 19, 12, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

        assertEquals(expectedEpoch, triggerEpoch)
    }

    @Test
    fun `calculateNextTriggerTime skips weekends when medication is weekday-only (Mon-Fri)`() {
        // Reference time is Friday evening (2026-08-21 20:00). Group is at 08:00 AM.
        val referenceNow = LocalDateTime.of(2026, 8, 21, 20, 0)
        val group = MedicationGroupEntity(id = 1, personId = 1, name = "Weekday Group", scheduledTime = LocalTime.of(8, 0))
        val weekdayMed = MedicationEntity(id = 10, name = "Workday Pill", daysOfWeekMask = 31) // Mon..Fri

        val triggerEpoch = scheduler.calculateNextTriggerTime(group, listOf(weekdayMed), referenceNow)
        // Next occurrence must skip Saturday (22) and Sunday (23) -> Monday 2026-08-24 08:00 AM
        val expectedEpoch = LocalDateTime.of(2026, 8, 24, 8, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

        assertEquals(expectedEpoch, triggerEpoch)
    }

    @Test
    fun `group with mixed medications triggers on day where any medication is active`() {
        // Reference time is Friday evening (2026-08-21 20:00). Group at 08:00 AM.
        // Med A: Mon-Fri (31)
        // Med B: Weekend-only (96)
        val referenceNow = LocalDateTime.of(2026, 8, 21, 20, 0)
        val group = MedicationGroupEntity(id = 1, personId = 1, name = "Daily Group", scheduledTime = LocalTime.of(8, 0))
        val weekdayMed = MedicationEntity(id = 10, name = "Weekday Pill", daysOfWeekMask = 31)
        val weekendMed = MedicationEntity(id = 11, name = "Weekend Vitamin", daysOfWeekMask = 96)

        val triggerEpoch = scheduler.calculateNextTriggerTime(group, listOf(weekdayMed, weekendMed), referenceNow)
        // Saturday morning (2026-08-22 08:00 AM) is enabled because Weekend Vitamin is active!
        val expectedEpoch = LocalDateTime.of(2026, 8, 22, 8, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

        assertEquals(expectedEpoch, triggerEpoch)
    }

    @Test
    fun `calculateNextTriggerTime rolls over to next occurrence when skipped today`() {
        val referenceNow = LocalDateTime.of(2026, 8, 17, 8, 0)
        val targetTime = LocalTime.of(12, 0)
        val monWedMask = 1 or (1 shl (java.time.DayOfWeek.WEDNESDAY.value - 1))
        val group = MedicationGroupEntity(
            id = 2,
            personId = 1,
            name = "Mon-Wed Dose",
            scheduledTime = targetTime,
            lastSkippedDate = LocalDate.of(2026, 8, 17) // Skipped Monday
        )
        val med = MedicationEntity(id = 10, name = "Mon-Wed Med", daysOfWeekMask = monWedMask)

        val triggerEpoch = scheduler.calculateNextTriggerTime(group, listOf(med), referenceNow)
        // Next occurrence should be Wednesday (2026-08-19 12:00)
        val expectedEpoch = LocalDateTime.of(2026, 8, 19, 12, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

        assertEquals(expectedEpoch, triggerEpoch)
    }

    @Test
    fun `calculateNextTriggerTime returns active snooze timestamp if snooze is in future`() {
        val referenceNow = LocalDateTime.of(2026, 8, 17, 8, 0)
        val referenceNowMs = referenceNow.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val snoozeEpoch = referenceNowMs + (10 * 60 * 1000L) // Snoozed for +10 minutes

        val group = MedicationGroupEntity(
            id = 3,
            personId = 1,
            name = "Snoozed Medication",
            scheduledTime = LocalTime.of(8, 0),
            snoozeUntilEpochMs = snoozeEpoch
        )
        val med = MedicationEntity(id = 10, name = "Med", daysOfWeekMask = 127)

        val triggerEpoch = scheduler.calculateNextTriggerTime(group, listOf(med), referenceNow)
        assertEquals(snoozeEpoch, triggerEpoch)
    }

    @Test
    fun `calculateNextTriggerTime ignores past expired snooze and rolls over to tomorrow`() {
        val referenceNow = LocalDateTime.of(2026, 8, 17, 8, 15)
        val referenceNowMs = referenceNow.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val expiredSnoozeEpoch = referenceNowMs - (5 * 60 * 1000L) // Expired 5 minutes ago

        val group = MedicationGroupEntity(
            id = 4,
            personId = 1,
            name = "Expired Snooze Medication",
            scheduledTime = LocalTime.of(8, 0),
            snoozeUntilEpochMs = expiredSnoozeEpoch
        )
        val med = MedicationEntity(id = 10, name = "Med", daysOfWeekMask = 127)

        val triggerEpoch = scheduler.calculateNextTriggerTime(group, listOf(med), referenceNow)
        val expectedTomorrowEpoch = LocalDateTime.of(2026, 8, 18, 8, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

        assertEquals(expectedTomorrowEpoch, triggerEpoch)
    }

    @Test
    fun `calculateNextTriggerTime treats empty days mask as every day instead of looping`() {
        val referenceNow = LocalDateTime.of(2026, 8, 17, 8, 0)
        val group = MedicationGroupEntity(
            id = 1, personId = 1, name = "No days", scheduledTime = LocalTime.of(9, 0)
        )
        val med = MedicationEntity(id = 10, name = "Empty mask", daysOfWeekMask = 0)

        val triggerEpoch = scheduler.calculateNextTriggerTime(group, listOf(med), referenceNow)

        val expected = LocalDateTime.of(2026, 8, 17, 9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(expected, triggerEpoch)
    }

    @Test
    fun `currentDoseDate keeps a dose answered after midnight on its scheduled day`() {
        // 22:00 dose postponed and answered at 04:00 the next morning
        val group = MedicationGroupEntity(id = 1, personId = 1, name = "Noche", scheduledTime = LocalTime.of(22, 0))
        val med = MedicationEntity(id = 10, name = "Med", daysOfWeekMask = 127)

        val doseDate = AndroidAlarmScheduler.currentDoseDate(group, listOf(med), LocalDateTime.of(2026, 8, 18, 4, 0))

        assertEquals(LocalDate.of(2026, 8, 17), doseDate)
    }

    @Test
    fun `currentDoseDate skips back over disabled days`() {
        // Monday-only dose (bit 1), asked on Wednesday
        val group = MedicationGroupEntity(
            id = 1, personId = 1, name = "Lunes", scheduledTime = LocalTime.of(8, 0)
        )
        val med = MedicationEntity(id = 10, name = "Mon Med", daysOfWeekMask = 1)

        val doseDate = AndroidAlarmScheduler.currentDoseDate(group, listOf(med), LocalDateTime.of(2026, 8, 19, 10, 0))

        assertEquals(LocalDate.of(2026, 8, 17), doseDate)
    }

    @Test
    fun `calculateNextTriggerTime skips the rest phase of a medication cycle`() {
        // 21 on / 7 off starting Monday 2026-08-03: day 21 (2026-08-24) is the first rest day
        val group = MedicationGroupEntity(
            id = 1, personId = 1, name = "Anticonceptivo", scheduledTime = LocalTime.of(9, 0)
        )
        val cyclicMed = MedicationEntity(
            id = 10, name = "Pill 21/7",
            cycleActiveDays = 21, cycleRestDays = 7, cycleStartDate = LocalDate.of(2026, 8, 3)
        )

        val trigger = scheduler.calculateNextTriggerTime(group, listOf(cyclicMed), LocalDateTime.of(2026, 8, 23, 10, 0))

        val expected = LocalDateTime.of(2026, 8, 31, 9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(expected, trigger)
    }

    @Test
    fun `currentDoseDate skips back over medication rest days`() {
        val group = MedicationGroupEntity(
            id = 1, personId = 1, name = "Anticonceptivo", scheduledTime = LocalTime.of(9, 0)
        )
        val cyclicMed = MedicationEntity(
            id = 10, name = "Pill 21/7",
            cycleActiveDays = 21, cycleRestDays = 7, cycleStartDate = LocalDate.of(2026, 8, 3)
        )

        val doseDate = AndroidAlarmScheduler.currentDoseDate(group, listOf(cyclicMed), LocalDateTime.of(2026, 8, 27, 10, 0))

        assertEquals(LocalDate.of(2026, 8, 23), doseDate)
    }

    private val lateGroup = MedicationGroupEntity(id = 1, personId = 1, name = "Noche", scheduledTime = LocalTime.of(23, 30))
    private val afterMidnight = LocalDateTime.of(2026, 8, 18, 0, 10)

    @Test
    fun `manualIntakeDate resolves last night's dose while it is snoozed past midnight`() {
        val snoozeUntil = LocalDateTime.of(2026, 8, 18, 0, 15).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val group = lateGroup.copy(snoozeUntilEpochMs = snoozeUntil)

        val date = AndroidAlarmScheduler.manualIntakeDate(group, isDoseNotificationActive = false, referenceNow = afterMidnight)

        assertEquals(LocalDate.of(2026, 8, 17), date)
    }

    @Test
    fun `manualIntakeDate resolves last night's dose while its notification is still up`() {
        val date = AndroidAlarmScheduler.manualIntakeDate(lateGroup, isDoseNotificationActive = true, referenceNow = afterMidnight)

        assertEquals(LocalDate.of(2026, 8, 17), date)
    }

    @Test
    fun `manualIntakeDate is today when last night's dose is no longer open`() {
        val answered = lateGroup.copy(lastTakenDate = LocalDate.of(2026, 8, 17))

        assertEquals(
            LocalDate.of(2026, 8, 18),
            AndroidAlarmScheduler.manualIntakeDate(answered, isDoseNotificationActive = true, referenceNow = afterMidnight)
        )
        assertEquals(
            LocalDate.of(2026, 8, 18),
            AndroidAlarmScheduler.manualIntakeDate(lateGroup, isDoseNotificationActive = false, referenceNow = afterMidnight)
        )
    }

    private val evening = MedicationGroupEntity(id = 2, personId = 1, name = "Tarde", scheduledTime = LocalTime.of(20, 0))
    private fun epochOf(dateTime: LocalDateTime) = dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun `snoozeTarget pushes an upcoming dose past its scheduled time, never earlier`() {
        val target = AndroidAlarmScheduler.snoozeTarget(
            evening, 15, isDoseNotificationActive = false, referenceNow = LocalDateTime.of(2026, 8, 17, 10, 0)
        )

        assertEquals(LocalDateTime.of(2026, 8, 17, 20, 15), target)
    }

    @Test
    fun `snoozeTarget counts from now for a dose already overdue`() {
        val target = AndroidAlarmScheduler.snoozeTarget(
            evening, 15, isDoseNotificationActive = false, referenceNow = LocalDateTime.of(2026, 8, 17, 20, 10)
        )

        assertEquals(LocalDateTime.of(2026, 8, 17, 20, 25), target)
    }

    @Test
    fun `snoozeTarget counts from now for a dose ringing from before midnight`() {
        val target = AndroidAlarmScheduler.snoozeTarget(
            lateGroup, 15, isDoseNotificationActive = true, referenceNow = afterMidnight
        )

        assertEquals(LocalDateTime.of(2026, 8, 18, 0, 25), target)
    }

    @Test
    fun `snoozeTarget accumulates on an active snooze`() {
        val now = LocalDateTime.of(2026, 8, 17, 20, 10)
        val snoozed = evening.copy(snoozeUntilEpochMs = epochOf(LocalDateTime.of(2026, 8, 17, 20, 40)))

        val target = AndroidAlarmScheduler.snoozeTarget(snoozed, 15, isDoseNotificationActive = true, referenceNow = now)

        assertEquals(LocalDateTime.of(2026, 8, 17, 20, 55), target)
    }

    @Test
    fun `resolution predicates treat a later stored date as resolved`() {
        val day = LocalDate.of(2026, 8, 17)
        val takenEarlyForTomorrow = evening.copy(lastTakenDate = day.plusDays(1))

        assertTrue(takenEarlyForTomorrow.isTakenFor(day))
        assertTrue(takenEarlyForTomorrow.isResolvedFor(day))
        assertEquals(false, evening.copy(lastSkippedDate = day.minusDays(1)).isResolvedFor(day))
    }

    @Test
    fun `manualIntakeDate is today for an early intake before today's time`() {
        val morning = lateGroup.copy(scheduledTime = LocalTime.of(14, 0))

        val date = AndroidAlarmScheduler.manualIntakeDate(
            morning, isDoseNotificationActive = false, referenceNow = LocalDateTime.of(2026, 8, 18, 10, 0)
        )

        assertEquals(LocalDate.of(2026, 8, 18), date)
    }
}
