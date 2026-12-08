package fr.olivier.forme.feature.movebreak.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import fr.olivier.forme.R
import fr.olivier.forme.core.di.ApplicationScope
import fr.olivier.forme.core.humor.Quip
import fr.olivier.forme.core.humor.QuipRepository
import fr.olivier.forme.feature.hydration.data.HydrationDao
import fr.olivier.forme.feature.hydration.data.HydrationSettingsRepository
import fr.olivier.forme.feature.movebreak.data.MoveBreakSettingsRepository
import fr.olivier.forme.feature.movebreak.domain.MoveBreakRules
import fr.olivier.forme.feature.movebreak.domain.MoveBreakSkip
import fr.olivier.forme.feature.movebreak.domain.MoveBreakState
import fr.olivier.forme.feature.sport.timer.RestTimer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Pause active" (V2.31): a reminder to stand up and walk a few minutes, as a chain of one-off WorkManager jobs (no
 * exact alarm) like the hydration reminders. Not sent on a day off, outside the hours, during a session, nor right
 * after a hydration reminder ([MoveBreakRules]). "Dans 15 min" puts it back 15 minutes later.
 */
@Singleton
class MoveBreakReminder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: MoveBreakSettingsRepository,
    private val water: HydrationSettingsRepository,
    private val dao: HydrationDao,
    private val quips: QuipRepository,
    private val clock: Clock,
) {
    /** Settings changed: the next reminder is set again from now (or cancelled when off). */
    suspend fun reschedule() = schedule(ExistingWorkPolicy.REPLACE)

    /** App started: a reminder already due is kept (opening the app must not push it back). */
    suspend fun ensureScheduled() = schedule(ExistingWorkPolicy.KEEP)

    private suspend fun schedule(policy: ExistingWorkPolicy, delayOverride: Duration? = null) {
        val s = settings.current()
        runCatching {
            val work = WorkManager.getInstance(context)
            if (!s.enabled) {
                work.cancelUniqueWork(WORK)
                return
            }
            val now = ZonedDateTime.now(clock)
            val delay = delayOverride?.toMillis()
                ?: Duration.between(now, MoveBreakRules.next(now, s.startMinutes, s.endMinutes, s.intervalMinutes, s.days)).toMillis().coerceAtLeast(0)
            work.enqueueUniqueWork(WORK, policy, OneTimeWorkRequestBuilder<MoveBreakWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).build())
        }.onFailure { Log.e("Forme", "Pause active scheduling failed", it) }
    }

    /** What decides the reminder now. */
    suspend fun state(): MoveBreakState {
        val s = settings.current()
        return MoveBreakState(
            now = LocalDateTime.now(clock),
            enabled = s.enabled,
            notificationsAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled(),
            days = s.days,
            startMinutes = s.startMinutes,
            endMinutes = s.endMinutes,
            sessionRunning = dao.countRunningSessions() > 0,
            waterReminderAt = water.lastReminderShownAt()?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), clock.zone) },
        )
    }

    /** Run by the worker: the reminder if due, then the next one (after this job ends). */
    suspend fun fire(): MoveBreakSkip? {
        val skip = MoveBreakRules.skip(state())
        if (skip == null) show()
        schedule(ExistingWorkPolicy.APPEND_OR_REPLACE)
        return skip
    }

    private suspend fun show() {
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.move_break_notification_title))
            .setContentText(quips.text(Quip.MOVE_BREAK_REMINDER))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(RestTimer.openAppIntent(context))
            .addAction(0, context.getString(R.string.move_break_done), actionIntent(context, ACTION_DONE, 1))
            .addAction(0, context.getString(R.string.move_break_snooze), actionIntent(context, ACTION_SNOOZE, 2))
            .build()
        RestTimer.notify(context, NOTIFICATION_ID, notification)
    }

    /** An action of the notification: it goes; "Dans 15 min" also puts the next reminder 15 minutes from now. */
    suspend fun onAction(action: String) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        if (action == ACTION_SNOOZE) schedule(ExistingWorkPolicy.REPLACE, MoveBreakRules.SNOOZE)
    }

    companion object {
        const val CHANNEL = "move_break"
        const val WORK = "move-break-reminder"
        const val NOTIFICATION_ID = 2_100
        const val ACTION_DONE = "fr.olivier.forme.MOVE_BREAK_DONE"
        const val ACTION_SNOOZE = "fr.olivier.forme.MOVE_BREAK_SNOOZE"
        private const val REQUEST_BASE = 210_000

        /** Its own channel: its sound or silence is set apart from the other reminders. */
        fun createChannel(context: Context) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.move_break_channel), NotificationManager.IMPORTANCE_DEFAULT),
            )
        }

        private fun actionIntent(context: Context, action: String, requestCode: Int): PendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_BASE + requestCode,
            Intent(context, MoveBreakReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/** One reminder of the chain. */
class MoveBreakWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun moveBreakReminder(): MoveBreakReminder
        fun moveBreakSettings(): MoveBreakSettingsRepository
    }

    override suspend fun doWork(): Result {
        val reminder = EntryPointAccessors.fromApplication(applicationContext, Deps::class.java).moveBreakReminder()
        runCatching { reminder.fire() }.onFailure { Log.e("Forme", "Pause active reminder failed", it) }
        return Result.success()
    }
}

/** "C'est fait" / "Dans 15 min" of the reminder, without opening the app. */
@AndroidEntryPoint
class MoveBreakReceiver : BroadcastReceiver() {
    @Inject lateinit var reminder: MoveBreakReminder
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action?.takeIf { it == MoveBreakReminder.ACTION_DONE || it == MoveBreakReminder.ACTION_SNOOZE } ?: return
        val pending = goAsync()
        scope.launch {
            try {
                reminder.onAction(action)
            } finally {
                pending.finish()
            }
        }
    }
}
