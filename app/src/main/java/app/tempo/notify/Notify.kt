package app.tempo.notify

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.tempo.MainActivity
import app.tempo.R
import app.tempo.TempoApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

object Notifier {
    const val CHANNEL_REMINDERS = "reminders"
    const val CHANNEL_FOCUS = "focus"
    private const val ID_REMINDER = 1
    private const val ID_FOCUS = 2

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_REMINDERS, context.getString(R.string.channel_reminders), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = context.getString(R.string.channel_reminders_desc) },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_FOCUS, context.getString(R.string.channel_focus), NotificationManager.IMPORTANCE_HIGH)
                .apply { description = context.getString(R.string.channel_focus_desc) },
        )
    }

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun showReminder(context: Context, title: String, text: String) = post(context, ID_REMINDER, CHANNEL_REMINDERS, title, text)

    fun showFocusDone(context: Context, subject: String, sprint: Boolean = false) =
        if (sprint) {
            post(context, ID_FOCUS, CHANNEL_FOCUS, "5 minutes done", "That was the hard part. Keep going with $subject?")
        } else {
            post(context, ID_FOCUS, CHANNEL_FOCUS, "Session complete", "How did $subject feel? Tap to check in.")
        }

    private fun post(context: Context, id: Int, channel: String, title: String, text: String) {
        if (!canPost(context)) return
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_tempo)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the post.
        }
    }
}

/**
 * Alarms for the daily reminder and the end of a focus session.
 * Both use inexact, Doze-friendly alarms, so no exact-alarm permission is needed;
 * a few minutes' drift is acceptable for these.
 */
class Alarms(private val context: Context) {
    private val am = context.getSystemService(AlarmManager::class.java)

    private fun reminderIntent() = PendingIntent.getBroadcast(
        context, 10, Intent(context, ReminderReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun focusIntent(subject: String = "", sprint: Boolean = false) = PendingIntent.getBroadcast(
        context, 11,
        Intent(context, FocusDoneReceiver::class.java).putExtra(EXTRA_SUBJECT, subject).putExtra(EXTRA_SPRINT, sprint),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun scheduleReminder(enabled: Boolean, minuteOfDay: Int) {
        am.cancel(reminderIntent())
        if (!enabled) return
        val zone = ZoneId.systemDefault()
        val time = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
        var next = LocalDate.now().atTime(time).atZone(zone)
        if (!next.toInstant().isAfter(java.time.Instant.now())) next = next.plusDays(1)
        am.setWindow(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), 10 * 60_000L, reminderIntent())
    }

    fun scheduleFocusEnd(atMillis: Long, subject: String, sprint: Boolean = false) {
        am.cancel(focusIntent())
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, focusIntent(subject, sprint))
    }

    fun cancelFocusEnd() = am.cancel(focusIntent())

    companion object {
        const val EXTRA_SUBJECT = "subject"
        const val EXTRA_SPRINT = "sprint"
    }
}

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

private fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    receiverScope.launch {
        try {
            block()
        } finally {
            pending.finish()
        }
    }
}

/** Daily reminder: rolls the plan over to today, posts today's sessions, schedules tomorrow's reminder. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as TempoApp).container
        runAsync {
            val repo = container.repository
            repo.openDay()
            val names = repo.todaysPlannedNames()
            if (names.isNotEmpty()) {
                val title = if (names.size == 1) "1 session today" else "${names.size} sessions today"
                Notifier.showReminder(context, title, names.joinToString(" · "))
            }
            val s = container.settings.current()
            container.alarms.scheduleReminder(s.reminderOn, s.reminderMinute)
        }
    }
}

class FocusDoneReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Notifier.showFocusDone(
            context,
            intent.getStringExtra(Alarms.EXTRA_SUBJECT).orEmpty().ifEmpty { "it" },
            sprint = intent.getBooleanExtra(Alarms.EXTRA_SPRINT, false),
        )
    }
}

/** Alarms are cleared on reboot and can drift on clock changes: put them back. */
class SystemEventsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in HANDLED) return
        val container = (context.applicationContext as TempoApp).container
        runAsync {
            val s = container.settings.current()
            container.alarms.scheduleReminder(s.reminderOn, s.reminderMinute)
            if (s.focusEndAt > System.currentTimeMillis()) container.alarms.scheduleFocusEnd(s.focusEndAt, "your subject", s.focusSprint)
        }
    }

    private companion object {
        val HANDLED = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
    }
}
