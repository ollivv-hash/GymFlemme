package fr.olivier.forme.feature.movebreak.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Pause active" (V2.31): a reminder to stand up and walk a few minutes, between [startMinutes] and [endMinutes]
 * (minutes after midnight) every [intervalMinutes], on [days]. Off until the user turns it on.
 */
data class MoveBreakSettings(
    val enabled: Boolean = false,
    val startMinutes: Int = 8 * 60,
    val endMinutes: Int = 18 * 60,
    val intervalMinutes: Int = 60,
    val days: Set<DayOfWeek> = WORK_DAYS,
) {
    companion object {
        val INTERVALS = listOf(30, 45, 60, 90, 120)
        val WORK_DAYS: Set<DayOfWeek> = DayOfWeek.entries.filter { it <= DayOfWeek.FRIDAY }.toSet()

        /** "1,2,3,4,5" (ISO day numbers); an empty or unreadable value gives the work days. */
        fun parseDays(text: String?): Set<DayOfWeek> =
            text?.split(',')?.mapNotNull { it.trim().toIntOrNull()?.takeIf { n -> n in 1..7 }?.let(DayOfWeek::of) }?.toSet()?.ifEmpty { null } ?: WORK_DAYS

        fun formatDays(days: Set<DayOfWeek>): String = days.map { it.value }.sorted().joinToString(",")
    }
}

/** Pause active settings in the app's DataStore (V2.31). */
@Singleton
class MoveBreakSettingsRepository @Inject constructor(private val dataStore: DataStore<Preferences>) {
    val settings: Flow<MoveBreakSettings> = dataStore.data.map { it.toSettings() }.distinctUntilChanged()

    suspend fun current(): MoveBreakSettings = settings.first()

    private fun Preferences.toSettings() = MoveBreakSettings(
        enabled = this[ENABLED] ?: false,
        startMinutes = this[START] ?: MoveBreakSettings().startMinutes,
        endMinutes = this[END] ?: MoveBreakSettings().endMinutes,
        intervalMinutes = this[INTERVAL] ?: MoveBreakSettings().intervalMinutes,
        days = MoveBreakSettings.parseDays(this[DAYS]),
    )

    /** At least one day is kept (none would mean "never": that is the switch's job). */
    suspend fun set(settings: MoveBreakSettings) {
        dataStore.edit {
            it[ENABLED] = settings.enabled
            it[START] = settings.startMinutes.coerceIn(0, 24 * 60 - 1)
            it[END] = settings.endMinutes.coerceIn(0, 24 * 60 - 1)
            it[INTERVAL] = settings.intervalMinutes.takeIf { m -> m in MoveBreakSettings.INTERVALS } ?: MoveBreakSettings().intervalMinutes
            it[DAYS] = MoveBreakSettings.formatDays(settings.days.ifEmpty { MoveBreakSettings.WORK_DAYS })
        }
    }

    private companion object {
        val ENABLED = booleanPreferencesKey("move_break_enabled")
        val START = intPreferencesKey("move_break_start")
        val END = intPreferencesKey("move_break_end")
        val INTERVAL = intPreferencesKey("move_break_interval")
        val DAYS = stringPreferencesKey("move_break_days")
    }
}
