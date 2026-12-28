// Days and times as people say them. The app is in English, so the names of days and months are too.
package phone.app.ui

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Clock = DateTimeFormatter.ofPattern("H:mm", Locale.ENGLISH)
private val LongDay = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)
private val LongDate = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)
private val ShortDay = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val ShortDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

fun timeOf(millis: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault())

fun clock(millis: Long): String = Clock.format(timeOf(millis))

// Above the messages of a day
fun dayName(day: LocalDate, today: LocalDate, todayName: String, yesterdayName: String): String = when {
    day == today -> todayName
    day == today.minusDays(1) -> yesterdayName
    day.year == today.year -> LongDay.format(day)
    else -> LongDate.format(day)
}

// At the right in the list: the time today, then the day
fun shortTime(millis: Long, today: LocalDate, yesterdayName: String): String {
    val time = timeOf(millis)
    val day = time.toLocalDate()
    return when {
        day == today -> Clock.format(time)
        day == today.minusDays(1) -> yesterdayName
        day.year == today.year -> ShortDay.format(day)
        else -> ShortDate.format(day)
    }
}

// "1:15", "1:02:09"
fun length(seconds: Long): String {
    val rest = "%02d".format(Locale.ENGLISH, seconds % 60)
    val minutes = seconds / 60
    return if (minutes < 60) "$minutes:$rest" else "${minutes / 60}:${"%02d".format(Locale.ENGLISH, minutes % 60)}:$rest"
}

fun fullTime(millis: Long): String = timeOf(millis).let { "${ShortDate.format(it)} · ${Clock.format(it)}" }
