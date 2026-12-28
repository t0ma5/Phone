// "Remind me": who to call back, and when. Kept in the settings, because Android forgets its alarms when the phone is turned off.
package phone.app.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import java.time.LocalDateTime
import java.time.ZoneId
import phone.app.calls.ReminderReceiver

// since: when it was asked for
data class Reminder(val number: String, val at: Long, val since: Long)

enum class Soon { HOUR, EVENING, MORNING }

private const val EVENING = 19
private const val MORNING = 9

// What can be chosen. In the evening there is only the next morning.
fun reminderTimes(now: LocalDateTime): List<Pair<Soon, LocalDateTime>> {
    val evening = now.toLocalDate().atTime(EVENING, 0)
    // At half past six "this evening" would be sooner than "in 1 hour"
    val later = if (now.plusHours(1).isBefore(evening)) Soon.EVENING to evening else Soon.MORNING to now.toLocalDate().plusDays(1).atTime(MORNING, 0)
    return listOf(Soon.HOUR to now.plusHours(1), later)
}

fun millisOf(time: LocalDateTime): Long = time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

class Reminders(private val context: Context, private val settings: Settings, private val numbers: Numbers, private val history: History) {
    // One for each number, the next one first. The number comes last, because only it can have spaces.
    val all: List<Reminder>
        get() = settings.reminders.mapNotNull { line ->
            val parts = line.split(' ', limit = 3)
            val at = parts.getOrNull(0)?.toLongOrNull()
            val since = parts.getOrNull(1)?.toLongOrNull()
            val number = parts.getOrNull(2)
            if (at == null || since == null || number.isNullOrBlank()) null else Reminder(number, at, since)
        }.sortedBy { it.at }

    // All of these on the main thread, so no two change the list at once

    fun find(number: String): Reminder? = numbers.key(number).let { key -> all.firstOrNull { numbers.key(it.number) == key } }

    fun set(number: String, at: Long) {
        if (number.isBlank()) return
        keep(all.filter { numbers.key(it.number) != numbers.key(number) } + Reminder(number, at, System.currentTimeMillis()))
    }

    fun remove(number: String) = keep(all.filter { numbers.key(it.number) != numbers.key(number) })

    // Those whose time has come. They are out of the list then.
    fun takeDue(now: Long): List<Reminder> {
        val (due, rest) = all.partition { it.at <= now }
        keep(rest)
        return due
    }

    private fun keep(next: List<Reminder>) {
        settings.reminders = next.map { "${it.at} ${it.since} ${it.number}" }.toSet()
        plan()
    }

    // One alarm, for the next one. Not to the minute: that would need another permission.
    fun plan() {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val wake = PendingIntent.getBroadcast(context, 0, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        try {
            val next = all.firstOrNull()
            if (next == null) alarms.cancel(wake) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, wake)
        } catch (e: RuntimeException) {
            Log.e("Phone", "No alarm for a reminder", e)
        }
    }

    // Waits for Android: not on the main thread. Whoever has talked to them since then needs no reminder.
    fun isDone(reminder: Reminder): Boolean =
        history.callsWith(listOf(reminder.number)).orEmpty().any { it.date > reminder.since && it.seconds > 0 && (it.kind == Kind.INCOMING || it.kind == Kind.OUTGOING) }
}
