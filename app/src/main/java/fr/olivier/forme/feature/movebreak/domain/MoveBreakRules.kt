package fr.olivier.forme.feature.movebreak.domain

import fr.olivier.forme.feature.hydration.domain.ReminderRules
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime

/** Why a pause active reminder is not sent (V2.31); null: it is sent. */
enum class MoveBreakSkip { DISABLED, NO_PERMISSION, DAY_OFF, OUT_OF_HOURS, SESSION_RUNNING, WATER_JUST_SENT }

/** What the reminder depends on, at the time it fires. */
data class MoveBreakState(
    val now: LocalDateTime,
    val enabled: Boolean,
    val notificationsAllowed: Boolean,
    val days: Set<DayOfWeek>,
    val startMinutes: Int,
    val endMinutes: Int,
    val sessionRunning: Boolean,
    /** Last hydration reminder shown (V2.29), if any. */
    val waterReminderAt: LocalDateTime?,
)

/** When the pause active reminder is sent, and when the next one is due (WorkManager, no exact alarm). */
object MoveBreakRules {
    /** A hydration reminder this recent: this one waits for its next slot (two notifications in a row are one too many). */
    val AFTER_WATER: Duration = Duration.ofMinutes(10)

    /** "Dans 15 min" of the notification. */
    val SNOOZE: Duration = Duration.ofMinutes(15)

    fun skip(state: MoveBreakState): MoveBreakSkip? = when {
        !state.enabled -> MoveBreakSkip.DISABLED
        !state.notificationsAllowed -> MoveBreakSkip.NO_PERMISSION
        state.now.dayOfWeek !in state.days -> MoveBreakSkip.DAY_OFF
        !ReminderRules.inHours(state.now.toLocalTime(), state.startMinutes, state.endMinutes) -> MoveBreakSkip.OUT_OF_HOURS
        state.sessionRunning -> MoveBreakSkip.SESSION_RUNNING
        state.waterReminderAt != null && !state.waterReminderAt.isAfter(state.now) &&
            Duration.between(state.waterReminderAt, state.now) < AFTER_WATER -> MoveBreakSkip.WATER_JUST_SENT
        else -> null
    }

    /**
     * The next reminder: [intervalMinutes] after [now] when both are within the hours of an allowed day, else the
     * start of the hours of the next allowed day (today's if it is still to come). The hours are those of
     * [ReminderRules.inHours]; an end before the start spans midnight.
     */
    fun next(now: ZonedDateTime, startMinutes: Int, endMinutes: Int, intervalMinutes: Int, days: Set<DayOfWeek>): ZonedDateTime {
        val allowed = days.ifEmpty { DayOfWeek.entries.toSet() }
        val candidate = now.plusMinutes(intervalMinutes.toLong()).withSecond(0).withNano(0)
        if (now.dayOfWeek in allowed && candidate.toLocalDate() == now.toLocalDate() &&
            ReminderRules.inHours(now.toLocalTime(), startMinutes, endMinutes) &&
            ReminderRules.inHours(candidate.toLocalTime(), startMinutes, endMinutes)
        ) {
            return candidate
        }
        val start = LocalTime.of(startMinutes / 60, startMinutes % 60)
        return (0..7L).asSequence()
            .map { now.toLocalDate().plusDays(it).atTime(start).atZone(now.zone) }
            .first { it.isAfter(now) && it.dayOfWeek in allowed }
    }
}
