package fr.olivier.forme.feature.movebreak

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import fr.olivier.forme.feature.movebreak.data.MoveBreakSettings
import fr.olivier.forme.feature.movebreak.data.MoveBreakSettingsRepository
import fr.olivier.forme.feature.movebreak.domain.MoveBreakRules
import fr.olivier.forme.feature.movebreak.domain.MoveBreakSkip
import fr.olivier.forme.feature.movebreak.domain.MoveBreakState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** V2.31: Pause active, when it is sent and when the next one is due; its settings. */
class MoveBreakTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val zone = ZoneId.of("Europe/Paris")
    private fun at(text: String): ZonedDateTime = LocalDateTime.parse(text).atZone(zone) // 2026-12-07 is a Monday

    private fun state(now: String, water: String? = null, session: Boolean = false, enabled: Boolean = true, allowed: Boolean = true) = MoveBreakState(
        now = LocalDateTime.parse(now),
        enabled = enabled,
        notificationsAllowed = allowed,
        days = MoveBreakSettings.WORK_DAYS,
        startMinutes = 8 * 60,
        endMinutes = 18 * 60,
        sessionRunning = session,
        waterReminderAt = water?.let(LocalDateTime::parse),
    )

    @Test
    fun sentOnWorkDaysWithinTheHoursOnly() {
        assertNull(MoveBreakRules.skip(state("2026-12-07T10:00")))
        assertNull(MoveBreakRules.skip(state("2026-12-07T18:00"))) // the end is included
        assertEquals(MoveBreakSkip.OUT_OF_HOURS, MoveBreakRules.skip(state("2026-12-07T07:59")))
        assertEquals(MoveBreakSkip.OUT_OF_HOURS, MoveBreakRules.skip(state("2026-12-07T18:30")))
        assertEquals(MoveBreakSkip.DAY_OFF, MoveBreakRules.skip(state("2026-12-12T10:00"))) // Saturday
        assertEquals(MoveBreakSkip.DISABLED, MoveBreakRules.skip(state("2026-12-07T10:00", enabled = false)))
        assertEquals(MoveBreakSkip.NO_PERMISSION, MoveBreakRules.skip(state("2026-12-07T10:00", allowed = false)))
        assertEquals(MoveBreakSkip.SESSION_RUNNING, MoveBreakRules.skip(state("2026-12-07T10:00", session = true)))
    }

    @Test
    fun waitsForTheNextSlotRightAfterAHydrationReminder() {
        assertEquals(MoveBreakSkip.WATER_JUST_SENT, MoveBreakRules.skip(state("2026-12-07T10:00", water = "2026-12-07T09:52")))
        assertNull(MoveBreakRules.skip(state("2026-12-07T10:00", water = "2026-12-07T09:50"))) // 10 min: far enough
        assertNull(MoveBreakRules.skip(state("2026-12-07T10:00", water = "2026-12-06T09:55")))
    }

    @Test
    fun nextReminderFollowsTheIntervalThenTheNextWorkDay() {
        val days = MoveBreakSettings.WORK_DAYS
        fun next(now: String, interval: Int = 60) = MoveBreakRules.next(at(now), 8 * 60, 18 * 60, interval, days)
        assertEquals(at("2026-12-07T11:00"), next("2026-12-07T10:00"))
        assertEquals(at("2026-12-07T10:45"), next("2026-12-07T10:00", 45))
        assertEquals(at("2026-12-07T18:00"), next("2026-12-07T17:00")) // the end of the hours is still sent
        assertEquals(at("2026-12-08T08:00"), next("2026-12-07T17:30")) // after the hours: tomorrow's start
        assertEquals(at("2026-12-07T08:00"), next("2026-12-07T06:00")) // before the hours: today's start
        assertEquals(at("2026-12-14T08:00"), next("2026-12-11T17:30")) // Friday evening: Monday
        assertEquals(at("2026-12-14T08:00"), next("2026-12-12T10:00")) // Saturday: Monday
        assertEquals(at("2026-12-13T08:00"), MoveBreakRules.next(at("2026-12-12T10:00"), 8 * 60, 18 * 60, 60, setOf(DayOfWeek.SUNDAY)))
    }

    @Test
    fun settingsAreOffByDefaultAndKeepAtLeastOneDay() = runTest {
        val repository = MoveBreakSettingsRepository(PreferenceDataStoreFactory.create(scope = backgroundScope) { File(tmp.root, "m.preferences_pb") })
        assertEquals(MoveBreakSettings(enabled = false, startMinutes = 480, endMinutes = 1080, intervalMinutes = 60, days = MoveBreakSettings.WORK_DAYS), repository.current())
        repository.set(MoveBreakSettings(enabled = true, intervalMinutes = 47, days = emptySet()))
        val saved = repository.current()
        assertEquals(60, saved.intervalMinutes) // not offered: the default
        assertEquals(MoveBreakSettings.WORK_DAYS, saved.days)
        repository.set(saved.copy(days = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)))
        assertEquals(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), repository.current().days)
        assertEquals(MoveBreakSettings.WORK_DAYS, MoveBreakSettings.parseDays("x,9"))
    }
}
