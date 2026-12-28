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

enum class Soon { HOUR, TODAY, EVENING, TOMORROW }

private const val EVENING = 19
private const val MORNING = 9

// A code of the phone company is nothing to be called back
fun canRemindOf(number: String) = number.isNotBlank() && number.none { it in "*#,;" }

// What can be chosen. In the evening there is only the next morning.
fun reminderTimes(now: LocalDateTime): List<Pair<Soon, LocalDateTime>> {
    val day = now.toLocalDate()
    // At half past six "this evening" would be sooner than "in 1 hour"
    val today = listOf(Soon.HOUR to now.plusHours(1), Soon.TODAY to day.atTime(MORNING, 0), Soon.EVENING to day.atTime(EVENING, 0)).filter { !it.second.isBefore(now.plusHours(1)) }
    return if (today.size > 1) today else today + (Soon.TOMORROW to day.plusDays(1).atTime(MORNING, 0))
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
        if (!canRemindOf(number)) return
        keep(all.filter { numbers.key(it.number) != numbers.key(number) } + Reminder(number, at, System.currentTimeMillis()))
    }

    fun remove(number: String) = keep(all.filter { numbers.key(it.number) != numbers.key(number) })

    // Those whose time has come. They are out of the list then.
    fun takeDue(now: Long): List<Reminder> {
        val (due, rest) = all.partition { it.at <= now }
        keep(rest, now)
        return due
    }

    private fun keep(next: List<Reminder>, now: Long = System.currentTimeMillis()) {
        settings.reminders = next.map { "${it.at} ${it.since} ${it.number}" }.toSet()
        plan(now)
    }

    // For the next one after now. Not to the minute: that would need another permission. Two alarms, and the first one to come counts:
    // one within ten minutes, but not while the phone sleeps deeply, and one that comes then too, but can be 45 minutes late.
    fun plan(now: Long) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        fun wake(code: Int) = PendingIntent.getBroadcast(context, code, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        try {
            val next = all.firstOrNull { it.at > now }
            if (next == null) {
                alarms.cancel(wake(0))
                alarms.cancel(wake(1))
            } else {
                alarms.setWindow(AlarmManager.RTC_WAKEUP, next.at, 10 * 60_000L, wake(0))
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, wake(1))
            }
        } catch (e: RuntimeException) {
            Log.e("Phone", "No alarm for a reminder", e)
        }
    }

    // Waits for Android: not on the main thread. Whoever has talked to them since then needs no reminder.
    fun isDone(reminder: Reminder): Boolean =
        history.callsWith(listOf(reminder.number)).orEmpty().any { it.date > reminder.since && it.seconds > 0 && (it.kind == Kind.INCOMING || it.kind == Kind.OUTGOING) }
}
