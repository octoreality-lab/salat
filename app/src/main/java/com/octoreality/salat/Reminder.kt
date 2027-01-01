package com.octoreality.salat

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime

/** When to remind: [delay] minutes after a salat. */
data class ReminderTime(val prayer: Int, val delay: Int) {
    fun on(date: LocalDate, place: Governorate): Int = prayerTimes(date, place)[prayer] + delay

    companion object {
        /** The longest one still ends before midnight after the latest العشاء of the year. */
        val DELAYS = listOf(15, 30, 45, 60, 90, 120)
        val USUAL = ReminderTime(prayer = PRAYERS - 1, delay = 60)
    }
}

/**
 * Once a day, at the time chosen in the settings, asks to mark the salats that are still empty for the default profile.
 * The alarm is set each time the app's process starts, and again after a restart of the phone,
 * an update of the app or a change of the clock.
 */
class Reminder : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        // A reminder that comes too late, on the next day, is dropped.
        val due = intent.action == ACTION_REMIND && intent.getLongExtra(EXTRA_DAY, 0) == today().toEpochDay()
        context.store.refreshReminder(due) { pending.finish() }
    }

    companion object {
        private const val ACTION_REMIND = "com.octoreality.salat.REMIND"
        private const val EXTRA_DAY = "day"
        private const val CHANNEL = "reminder"
        private const val ID = 1
        private const val WINDOW = 10 * 60_000L

        /** The first reminder after [now]. */
        fun next(now: ZonedDateTime, time: ReminderTime, place: Governorate): ZonedDateTime {
            fun on(date: LocalDate) = date.atStartOfDay(TUNIS).plusMinutes(time.on(date, place).toLong())
            val date = now.withZoneSameInstant(TUNIS).toLocalDate()
            return on(date).takeIf { it.isAfter(now) } ?: on(date.plusDays(1))
        }

        /**
         * Exact alarms need a special permission, so two alarms are set: one within ten minutes of the time,
         * and one that also works while the phone sleeps deeply. The first to come moves both to the next day.
         */
        fun schedule(context: Context, time: ReminderTime, place: Governorate) {
            val at = next(ZonedDateTime.now(TUNIS), time, place)
            val day = at.toLocalDate().toEpochDay()
            val millis = at.toInstant().toEpochMilli()
            val alarms = context.getSystemService(AlarmManager::class.java)
            alarms.setWindow(AlarmManager.RTC_WAKEUP, millis, WINDOW, remindIntent(context, 0, day))
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, remindIntent(context, 1, day))
        }

        private fun remindIntent(context: Context, code: Int, day: Long): PendingIntent = PendingIntent.getBroadcast(
            context,
            code,
            Intent(context, Reminder::class.java).setAction(ACTION_REMIND).putExtra(EXTRA_DAY, day),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        /** Shows the salats of today that are missing from [packed], or nothing when all are marked. */
        fun show(context: Context, time: ReminderTime, packed: Int) {
            val missing = missing(time, packed).ifEmpty { return }
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.reminder), NotificationManager.IMPORTANCE_DEFAULT),
            )
            val names = context.resources.getStringArray(R.array.prayers)
            val text = context.getString(R.string.reminder_text, missing.joinToString("، ") { names[it] })
            // Opens on today and the default profile, wherever the app was left.
            val open = PendingIntent.getActivity(
                context,
                1,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                PendingIntent.FLAG_IMMUTABLE,
            )
            val now = ZonedDateTime.now(TUNIS)
            val untilMidnight = Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay(TUNIS))
            manager.notify(
                ID,
                Notification.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setColor(context.getColor(R.color.mosque))
                    .setContentTitle(context.getString(R.string.reminder_title))
                    .setContentText(text)
                    .setStyle(Notification.BigTextStyle().bigText(text))
                    .setCategory(Notification.CATEGORY_REMINDER)
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .setTimeoutAfter(untilMidnight.toMillis())
                    .build(),
            )
        }

        /** Today is now [packed]: a reminder on screen goes away once nothing is missing. */
        fun update(context: Context, time: ReminderTime, packed: Int) {
            if (missing(time, packed).isEmpty()) context.getSystemService(NotificationManager::class.java).cancel(ID)
        }

        /** Salats after the one that the reminder follows are not due yet. */
        private fun missing(time: ReminderTime, packed: Int): List<Int> =
            (0..time.prayer).filter { packed.statusOf(it) == Status.NONE }
    }
}
