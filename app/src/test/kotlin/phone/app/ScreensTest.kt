package phone.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.provider.CallLog.Calls
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import phone.app.calls.Info
import phone.app.calls.Phase
import phone.app.calls.Sound
import phone.app.calls.Way
import phone.app.calls.WayKind

private typealias PhoneRule = AndroidComposeTestRule<*, out ComponentActivity>

private fun PhoneRule.waitFor(condition: () -> Boolean) = waitUntil(20_000) {
    // The clock stands still in tests, and the app waits a moment before it reads the list again
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
    condition()
}

private fun PhoneRule.waitForText(text: String) = waitFor { onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

// Saved in build/screenshots
private fun PhoneRule.picture(name: String) {
    waitForIdle()
    val file = File(System.getProperty("screenshots")!!, "$name.png").apply { parentFile!!.mkdirs() }
    runOnUiThread {
        // The window in front, for example a menu
        val view = WindowInspector.getGlobalWindowViews().last { it.width > 0 && it.height > 0 }
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

// Runs the real app without a phone
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h740dp-xhdpi")
class ScreensTest {
    // The app reads the history as soon as it starts, so it must be there before
    @get:Rule(order = 0)
    val phone = object : ExternalResource() {
        override fun before() {
            installPhone()
            val now = System.currentTimeMillis()
            val day = 86_400_000L
            FakeHistory.add(STRANGER, Calls.MISSED_TYPE, now - 60_000, isNew = true)
            // At noon, so both are on the same day at any time of the test
            val noon = LocalDate.now().minusDays(2).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            FakeHistory.add(ANNA_WORK, Calls.INCOMING_TYPE, noon, 75)
            FakeHistory.add(ANNA_WORK, Calls.OUTGOING_TYPE, noon - 60_000, 12)
            FakeHistory.add(JOSE, Calls.OUTGOING_TYPE, now - 3 * day, 600)
            FakeHistory.add("", Calls.INCOMING_TYPE, now - 4 * day, 5)
        }
    }

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    private val app get() = rule.activity.application as PhoneApp

    @Test
    fun `list, light and large`() {
        rule.waitForText("Anna Maria (2)")
        rule.waitForText("Hidden number")
        rule.picture("calls")
        // Whoever sees the list has seen the missed calls
        rule.waitFor { app.history.missed().isEmpty() }
        rule.runOnUiThread { app.settings.light = true }
        rule.picture("calls-light")
        rule.runOnUiThread { app.settings.light = false }
        RuntimeEnvironment.setFontScale(2f)
        rule.picture("calls-large")
    }

    @Test
    fun `delete and undo`() {
        rule.waitForText("José")
        rule.onNodeWithText("José", substring = true).performTouchInput { longClick() }
        rule.waitForText("1 selected")
        rule.onNodeWithContentDescription("Delete").performClick()
        rule.waitForText("Call deleted")
        rule.onNodeWithText("Undo").performClick()
        rule.waitForText("José")
        assertEquals(5, FakeHistory.count())
    }

    @Test
    fun `dial pad finds names and numbers`() {
        rule.onNodeWithContentDescription("Dial pad").performClick()
        for (key in "567") rule.onNodeWithContentDescription("$key").performClick()
        rule.waitForText("José")
        rule.picture("dial")
        rule.onNodeWithText("Call").assertIsDisplayed()
        RuntimeEnvironment.setFontScale(2f)
        rule.picture("dial-large")
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-land-xhdpi")
    fun `dial pad sideways`() {
        rule.onNodeWithContentDescription("Dial pad").performClick()
        rule.waitForText("Call")
        rule.onNodeWithText("Call").assertIsDisplayed()
        rule.picture("dial-sideways")
    }

    @Test
    fun `favorites, one number, search and settings`() {
        rule.onNodeWithText("Favorites").performClick()
        rule.waitForText("Anna Maria")
        rule.picture("favorites")
        rule.onNodeWithText("Anna Maria").performClick()
        rule.waitForText("Which number?")
        rule.picture("which-number")
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithContentDescription("Details").performClick()
        rule.waitForText("1:15")
        rule.picture("number")
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithContentDescription("Menu").performClick()
        rule.onNodeWithText("Settings").performClick()
        rule.waitForText("Always begin with the speaker")
        rule.picture("settings")
    }

    @Test
    fun `asks before calling, if that is turned on`() {
        rule.runOnUiThread { app.settings.asksFirst = true }
        rule.waitForText("José")
        rule.onNodeWithText("José", substring = true).performClick()
        rule.waitForText("Call José?")
        rule.picture("ask-first")
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("Call José?").assertDoesNotExist()
    }

    @Test
    fun `a reminder is set, shown and removed`() {
        rule.waitForText("José")
        rule.onAllNodesWithContentDescription("Details")[2].performClick()
        rule.waitForText("10:00")
        rule.onNodeWithContentDescription("Menu").performClick()
        rule.onNodeWithText("Remind me").performClick()
        rule.waitForText("In 1 hour")
        rule.picture("remind")
        rule.onNodeWithText("In 1 hour").performClick()
        rule.waitForText("Reminder: ")
        assertEquals(listOf(JOSE), app.reminders.all.map { it.number })
        rule.picture("number-reminder")
        rule.onNodeWithContentDescription("Menu").performClick()
        rule.onNodeWithText("Remove reminder").performClick()
        rule.waitForText("Reminder removed")
        assertEquals(0, app.reminders.all.size)
    }

    @Test
    fun `similar numbers are silenced from the page of a stranger`() {
        rule.waitForText("José")
        rule.onAllNodesWithContentDescription("Details").onFirst().performClick()
        rule.waitForText("Add to contacts")
        rule.onNodeWithContentDescription("Menu").performClick()
        rule.onNodeWithText("Silence similar numbers").performClick()
        rule.onNodeWithText("Silence them").performClick()
        rule.waitForText("Tap to let them ring again")
        assertEquals(listOf("+35850444"), app.settings.series.map { it.start })
        rule.picture("series")
    }

    @Test
    fun `a note is written, shown and removed`() {
        fun write(text: String) {
            rule.onNodeWithContentDescription("Menu").performClick()
            rule.onNodeWithText("Note").performClick()
            rule.waitForText("Save")
            rule.onNode(hasSetTextAction()).performTextReplacement(text)
        }
        rule.waitForText("José")
        rule.onAllNodesWithContentDescription("Details").onFirst().performClick()
        rule.waitForText("Add to contacts")
        write("Plumber")
        rule.picture("note")
        rule.onNodeWithText("Save").performClick()
        rule.waitFor { app.noteOf(STRANGER) == "Plumber" }
        rule.waitForText("Plumber")
        rule.picture("number-note")
        write("")
        rule.onNodeWithText("Save").performClick()
        rule.waitForText("Note removed")
        assertEquals("", app.noteOf(STRANGER))
    }

    @Test
    fun `the way back to the call`() {
        rule.runOnUiThread { app.calls.add(FakeLine(Info(1, Phase.ACTIVE, ANNA, since = System.currentTimeMillis()), app.calls)) }
        rule.waitForText("Call with Anna Maria")
        rule.picture("calls-ongoing")
        rule.runOnUiThread { app.calls.clear() }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h740dp-xhdpi")
class CallScreensTest {
    private lateinit var line: FakeLine

    // Without a call the page closes at once, so it must be there before
    @get:Rule(order = 0)
    val phone = object : ExternalResource() {
        override fun before() {
            val app = installPhone()
            line = FakeLine(Info(1, Phase.RINGING, ANNA, isIncoming = true, canDeclineWithText = true, canHold = true), app.calls)
            app.calls.add(line)
        }
    }

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<CallActivity>()

    private val app get() = rule.activity.application as PhoneApp

    @Test
    fun `ringing, talking and hanging up`() {
        rule.onNodeWithText("Answer").assertIsDisplayed()
        rule.waitForText("Anna Maria")
        rule.picture("ringing")
        rule.onNodeWithText("Answer").performClick()
        rule.waitForText("Mute")
        val ear = Way(WayKind.EAR, "1")
        val speaker = Way(WayKind.SPEAKER, "8")
        rule.runOnUiThread { app.calls.heard(Sound(true, ear, listOf(ear, speaker))) }
        rule.picture("talking")
        rule.onNodeWithText("Keypad").performClick()
        rule.waitForText("Hide keys")
        rule.picture("talking-keys")
        rule.onNodeWithText("Hide keys").performClick()
        rule.onNodeWithText("Hang up").performClick()
        assertEquals(listOf("answer", "hang up"), line.asked)
    }

    @Test
    fun `buttons are there with the largest font too`() {
        RuntimeEnvironment.setFontScale(2f)
        rule.waitForText("Answer")
        rule.onNodeWithText("Answer").assertIsDisplayed()
        rule.onNodeWithText("Decline").assertIsDisplayed()
        rule.picture("ringing-large")
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-land-xhdpi")
    fun `buttons are there with the phone held sideways too`() {
        rule.waitForText("Answer")
        rule.onNodeWithText("Answer").assertIsDisplayed()
        rule.picture("ringing-sideways")
        rule.onNodeWithText("Answer").performClick()
        rule.waitForText("Keypad")
        rule.onNodeWithText("Hang up").assertIsDisplayed()
        rule.onNodeWithText("Keypad").performScrollTo().performClick()
        rule.waitForText("Hide keys")
        rule.onNodeWithText("Hang up").assertIsDisplayed()
        rule.picture("talking-sideways")
    }

    @Test
    fun `talking with the largest font`() {
        RuntimeEnvironment.setFontScale(2f)
        rule.onNodeWithText("Answer").performClick()
        rule.waitForText("Keypad")
        rule.picture("talking-large")
        rule.onNodeWithText("Keypad").performScrollTo().performClick()
        rule.waitForText("Hide keys")
        rule.onNodeWithText("Hang up").assertIsDisplayed()
        rule.picture("talking-keys-large")
    }

    @Test
    fun `the note is there while it rings`() {
        rule.runOnUiThread { app.settings.setNote(app.numbers.key(ANNA), "Knows a good plumber, call after 5") }
        rule.waitForText("Knows a good plumber")
        rule.onNodeWithText("Answer").assertIsDisplayed()
        rule.picture("ringing-note")
    }

    @Test
    fun `a reminder instead of answering`() {
        rule.onNodeWithText("Remind me").performClick()
        rule.waitForText("In 1 hour")
        rule.onNodeWithText("In 1 hour").performClick()
        assertEquals(listOf("decline"), line.asked)
        assertEquals(1, (RuntimeEnvironment.getApplication() as PhoneApp).reminders.all.size)
    }

    @Test
    fun `a message instead of answering`() {
        rule.onNodeWithText("Send a message").performClick()
        rule.waitForText("I'll call you back.")
        rule.picture("ringing-message")
        rule.onNodeWithText("I'll call you back.").performClick()
        assertEquals(listOf("decline: I'll call you back."), line.asked)
    }

    @Test
    fun `a second call rings, and the first can still be hung up`() {
        rule.onNodeWithText("Answer").performClick()
        rule.runOnUiThread { app.calls.add(FakeLine(Info(2, Phase.RINGING, JOSE, isIncoming = true), app.calls)) }
        rule.waitForText("José")
        rule.onAllNodesWithText("Hang up").onFirst().assertIsDisplayed()
        rule.onNodeWithText("Decline").assertIsDisplayed()
        rule.picture("second-call")
    }
}
