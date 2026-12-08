package fr.olivier.forme.core

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import fr.olivier.forme.core.backup.AutoBackupScheduler
import fr.olivier.forme.core.di.ApplicationScope
import fr.olivier.forme.core.launch.QuickAction
import fr.olivier.forme.feature.hydration.reminder.HydrationReminder
import fr.olivier.forme.feature.movebreak.reminder.MoveBreakReminder
import fr.olivier.forme.feature.badges.reminder.ChallengeReminder
import fr.olivier.forme.feature.library.data.ExerciseLibraryLoader
import fr.olivier.forme.feature.nutrition.data.CiqualLoader
import fr.olivier.forme.feature.nutrition.reminder.SupplementReminder
import fr.olivier.forme.feature.widget.WidgetRefresher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Background work run once per process start. */
@Singleton
class AppStartup @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    private val ciqual: CiqualLoader,
    private val supplementReminder: SupplementReminder,
    private val challengeReminder: ChallengeReminder,
    private val autoBackup: AutoBackupScheduler,
    private val widget: WidgetRefresher,
    private val library: ExerciseLibraryLoader,
    private val hydrationReminder: HydrationReminder,
    private val moveBreakReminder: MoveBreakReminder,
) {
    fun run() {
        autoBackup.scheduleDaily()
        widget.start()
        runCatching { QuickAction.publishShortcuts(context) }.onFailure { Log.e("Forme", "Shortcuts publishing failed", it) }
        scope.launch {
            runCatching { supplementReminder.reschedule() }.onFailure { Log.e("Forme", "Reminder scheduling failed", it) }
            runCatching { challengeReminder.reschedule() }.onFailure { Log.e("Forme", "Challenge reminder scheduling failed", it) }
            hydrationReminder.ensureScheduled() // V2.29
            moveBreakReminder.ensureScheduled() // V2.31
            runCatching { ciqual.ensureLoaded() }.onFailure { Log.e("Forme", "Ciqual load failed", it) }
        }
        // Not queued behind the (longer) Ciqual load: the exercise sheets need it on the first launch.
        scope.launch {
            runCatching { library.ensureLoaded() }.onFailure { Log.e("Forme", "Exercise library load failed", it) }
        }
    }
}
