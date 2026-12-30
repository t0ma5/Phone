package phone.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.provider.CallLog.Calls
import java.io.StringReader
import java.io.StringWriter
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import phone.app.calls.ReminderReceiver
import phone.app.data.Entry
import phone.app.data.Kind
import phone.app.data.Soon
import phone.app.data.group
import phone.app.data.isCommand
import phone.app.data.keysOf
import phone.app.data.matches
import phone.app.data.readCalls
import phone.app.data.reminderTimes
import phone.app.data.secretOf
import phone.app.data.writeCalls
import phone.app.ui.length

private const val HOUR = 3_600_000L

// 15 January 2027, 08:00 in UTC
private const val MORNING = 1_800_000_000_000L

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DataTest {
    private lateinit var app: PhoneApp

    @Before
    fun install() {
        app = installPhone()
    }

    private fun entry(id: Long, number: String, date: Long, kind: Kind = Kind.INCOMING) = Entry(id, number, kind, date, 0, "")

    @Test
    fun `names by keys`() {
        assertEquals(2, matches(keysOf("Anna Maria"), "2662"))
        assertEquals(1, matches(keysOf("Anna Maria"), "6274"))
        assertEquals(2, matches(keysOf("Anna Maria"), "266262"))
        assertEquals(2, matches(keysOf("José"), "5673"))
        assertEquals(0, matches(keysOf("Anna Maria"), "662"))
        assertEquals(0, matches(keysOf("Анна"), "2"))
    }

    @Test
    fun `the same number, written in different ways`() {
        val numbers = app.numbers
        assertEquals(numbers.key("+358 40 1111111"), numbers.key("040 111 1111"))
        assertTrue(numbers.contains(ANNA, "040"))
        assertTrue(numbers.contains(ANNA, "40 11"))
        assertTrue(numbers.contains(ANNA, "1111"))
        // Not just anywhere in the number
        assertFalse(numbers.contains("+358501140111", "0401"))
        assertFalse(numbers.contains(ANNA, "050"))
    }

    @Test
    fun `calls in a row are one, on the same day`() {
        val calls = listOf(
            entry(5, ANNA, MORNING), entry(4, "0401111111", MORNING - HOUR), entry(3, JOSE, MORNING - 2 * HOUR), entry(2, ANNA, MORNING - 3 * HOUR), entry(1, ANNA, MORNING - 24 * HOUR),
        )
        assertEquals(listOf(listOf(5L, 4L), listOf(3L), listOf(2L), listOf(1L)), group(calls, app.numbers::key, ZoneOffset.UTC).map { it.ids })
    }

    @Test
    fun `finds the calls with a number, and the hidden ones`() {
        FakeHistory.add(ANNA, Calls.INCOMING_TYPE, MORNING)
        FakeHistory.add("040 111 1111", Calls.OUTGOING_TYPE, MORNING - HOUR)
        FakeHistory.add(JOSE, Calls.MISSED_TYPE, MORNING - 2 * HOUR, isNew = true)
        FakeHistory.add("", Calls.MISSED_TYPE, MORNING - 3 * HOUR)
        assertEquals(listOf(MORNING, MORNING - HOUR), app.history.callsWith(listOf(ANNA))?.map { it.date })
        assertEquals(listOf(MORNING - 3 * HOUR), app.history.callsWith(listOf(""))?.map { it.date })
        assertEquals(listOf(JOSE), app.history.missed().map { it.number })
        app.history.markSeen()
        assertTrue(app.history.missed().isEmpty())
    }

    @Test
    fun `an import adds each call once, and no voicemail`() {
        FakeHistory.add(ANNA, Calls.OUTGOING_TYPE, MORNING, 75)
        val file = java.io.File.createTempFile("calls", ".json")
        file.bufferedWriter().use {
            writeCalls(it, listOf(Entry(0, ANNA, Kind.OUTGOING, MORNING, 75, ""), Entry(0, JOSE, Kind.MISSED, MORNING - HOUR, 0, ""), Entry(0, JOSE, Kind.VOICEMAIL, MORNING, 9, "")))
        }
        repeat(2) {
            app.historyFile.outcome = null
            app.historyFile.load(Uri.fromFile(file))
            val end = System.currentTimeMillis() + 20_000
            while (app.historyFile.outcome == null && System.currentTimeMillis() < end) {
                Thread.sleep(20)
                shadowOf(Looper.getMainLooper()).idle()
            }
            assertEquals(if (it == 0) 1 else 0, app.historyFile.outcome?.done)
            assertEquals(2, FakeHistory.count())
        }
    }

    @Test
    fun `a SIM for a number is remembered, and forgotten`() {
        app.settings.setSimFor(ANNA, "sim 1")
        app.settings.setSimFor("My company", "sim 2")
        assertEquals("sim 1", app.settings.simFor(ANNA))
        assertEquals("sim 2", app.settings.simFor("My company"))
        app.settings.setSimFor(ANNA, null)
        assertNull(app.settings.simFor(ANNA))
    }

    @Test
    fun `numbers that begin the same`() {
        val numbers = app.numbers
        // With and without the country code of the SIM card
        assertEquals("+35850", numbers.seriesOf("050")?.start)
        assertEquals("+44203", numbers.seriesOf("+44 20 3")?.start)
        assertEquals("+44203", numbers.seriesOf("0044 203")?.start)
        // A whole country
        assertNull(numbers.seriesOf("+44"))
        assertNull(numbers.seriesOf("Anna"))
        val series = listOf(numbers.seriesOf("050 444")!!)
        assertTrue(numbers.isIn(series, STRANGER))
        assertTrue(numbers.isIn(series, "0504449999"))
        // One that doesn't exist
        assertTrue(numbers.isIn(series, "050444"))
        assertFalse(numbers.isIn(series, ANNA))
        app.settings.addSeries(series.single())
        assertEquals(series, app.settings.series)
        app.settings.removeSeries(series.single())
        assertTrue(app.settings.series.isEmpty())
    }

    @Test
    fun `when to be reminded`() {
        val day = LocalDate.of(2027, 1, 15)
        fun times(hour: Int, minute: Int) = reminderTimes(day.atTime(hour, minute)).map { it.first to it.second }
        assertEquals(listOf(Soon.HOUR to day.atTime(11, 5), Soon.EVENING to day.atTime(19, 0)), times(10, 5))
        assertEquals(listOf(Soon.HOUR to day.atTime(19, 30), Soon.TOMORROW to day.plusDays(1).atTime(9, 0)), times(18, 30))
        assertEquals(listOf(Soon.HOUR, Soon.TODAY, Soon.EVENING), times(0, 30).map { it.first })
    }

    @Test
    fun `a reminder comes once, one for each number, and not after a talk`() {
        val now = System.currentTimeMillis()
        val reminders = app.reminders
        reminders.set(ANNA, now + 5000)
        reminders.set("040 111 1111", now + 1000)
        reminders.set(JOSE, now + 9000)
        assertEquals(listOf("040 111 1111", JOSE), reminders.all.map { it.number })
        assertNotNull(shadowOf(app.getSystemService(AlarmManager::class.java)).peekNextScheduledAlarm())
        assertTrue(reminders.takeDue(now).isEmpty())
        val due = reminders.takeDue(now + 2000).single()
        assertEquals(listOf(JOSE), reminders.all.map { it.number })
        assertFalse(reminders.isDone(due))
        // Nobody answered
        FakeHistory.add(ANNA, Calls.OUTGOING_TYPE, due.since + 1, 0)
        assertFalse(reminders.isDone(due))
        FakeHistory.add(ANNA, Calls.OUTGOING_TYPE, due.since + 2, 30)
        assertTrue(reminders.isDone(due))
        reminders.remove(JOSE)
        assertNull(shadowOf(app.getSystemService(AlarmManager::class.java)).peekNextScheduledAlarm())
    }

    private fun waitForNotification(): Notification {
        val manager = shadowOf(app.getSystemService(NotificationManager::class.java))
        val end = System.currentTimeMillis() + 20_000
        while (manager.allNotifications.isEmpty() && System.currentTimeMillis() < end) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
        }
        return manager.allNotifications.single()
    }

    @Test
    fun `a reminder waits while notifications are off`() {
        val manager = shadowOf(app.getSystemService(NotificationManager::class.java))
        app.reminders.set(ANNA, System.currentTimeMillis() - 1)
        manager.setNotificationsEnabled(false)
        ReminderReceiver().onReceive(app, Intent())
        assertEquals(1, app.reminders.all.size)
        manager.setNotificationsEnabled(true)
        ReminderReceiver().onReceive(app, Intent())
        assertEquals(0, app.reminders.all.size)
        // Not only a check: work that goes on would reach into the next test
        assertEquals("Anna Maria", waitForNotification().extras.getString("android.title"))
    }

    @Test
    fun `a note belongs to the number, however it is written`() {
        app.settings.setNote(app.numbers.key(ANNA), " Plumber, call after 5 ")
        assertEquals("Plumber, call after 5", app.noteOf("040 1111111"))
        assertEquals("", app.noteOf(JOSE))
        assertEquals("", app.noteOf(""))
        app.settings.setNote(app.numbers.key(ANNA), " ")
        assertEquals("", app.noteOf(ANNA))
    }

    @Test
    fun `no reminder for a code`() {
        app.reminders.set("*21*0401111111#", System.currentTimeMillis() + 1000)
        assertTrue(app.reminders.all.isEmpty())
    }

    @Test
    fun `the notification of a reminder`() {
        app.reminders.set(ANNA, System.currentTimeMillis() - 1)
        ReminderReceiver().onReceive(app, Intent())
        val notification = waitForNotification()
        assertEquals("Anna Maria", notification.extras.getString("android.title"))
        assertEquals(listOf("Call back", "In 1 hour"), notification.actions.map { it.title.toString() })
        assertTrue(app.reminders.all.isEmpty())
    }

    @Test
    fun `who is in the contacts`() {
        assertEquals(true, app.contacts.isContactNow("0401111111"))
        assertEquals(false, app.contacts.isContactNow(STRANGER))
        assertEquals("José", app.contacts.nameNow(JOSE))
    }

    @Test
    fun `written and read again`() {
        val calls = listOf(Entry(0, ANNA, Kind.OUTGOING, MORNING, 75, "sim 1"), Entry(0, "", Kind.MISSED, MORNING - HOUR, 0, ""))
        val file = StringWriter().also { writeCalls(it, calls) }.toString()
        assertEquals(calls, readCalls(StringReader(file)))
    }

    @Test
    fun `reads the file of Fossify Phone`() {
        val file = """[{"id":7,"phoneNumber":"$ANNA","name":"Anna","photoUri":"","startTS":$MORNING,"duration":12,"type":2,"simID":1,"simColor":-1,"specificNumber":"","specificType":"",
            "isUnknownNumber":false,"groupedCalls":[{"phoneNumber":"$ANNA","startTS":1799990000,"duration":0,"type":3,"isUnknownNumber":false,"groupedCalls":null}]}]"""
        assertEquals(
            listOf(Entry(0, ANNA, Kind.OUTGOING, MORNING, 12, ""), Entry(0, ANNA, Kind.MISSED, 1_799_990_000_000, 0, "")),
            readCalls(StringReader(file)),
        )
    }

    @Test
    fun `another file is refused`() {
        assertThrows(Exception::class.java) { readCalls(StringReader("""{"notes":[]}""")) }
        assertThrows(Exception::class.java) { readCalls(StringReader("Hello")) }
    }

    @Test
    fun `codes`() {
        assertEquals("4636", secretOf("*#*#4636#*#*"))
        assertNull(secretOf("*#06#"))
        assertTrue(isCommand("*#06#"))
        assertTrue(isCommand("*100#"))
        assertFalse(isCommand("0401111111"))
    }

    @Test
    fun `links fill in the number`() {
        fun read(action: String, address: String?) = readStart(Intent(action, address?.let(Uri::parse)), "secret")
        assertEquals("+358401111111", read(Intent.ACTION_VIEW, "tel:+358%2040%201111111")?.number)
        assertEquals("", read(Intent.ACTION_DIAL, null)?.number)
        assertNull(read(Intent.ACTION_MAIN, null))
        // Another app can't open the question of the reminder
        assertNull(read(MainActivity.REMIND, "tel:$ANNA"))
        val own = Intent(MainActivity.REMIND, Uri.parse("tel:$ANNA")).putExtra(MainActivity.TOKEN, "secret")
        assertEquals(true, readStart(own, "secret")?.isReminder)
    }

    @Test
    fun lengths() {
        assertEquals("0:07", length(7))
        assertEquals("1:15", length(75))
        assertEquals("1:02:09", length(3729))
    }
}
