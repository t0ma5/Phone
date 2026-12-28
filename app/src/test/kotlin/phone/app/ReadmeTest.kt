package phone.app

import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.provider.CallLog.Calls
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowNotificationManager
import phone.app.calls.Info
import phone.app.calls.Phase
import phone.app.calls.Sound
import phone.app.calls.Way
import phone.app.calls.WayKind

// Numbers that are kept free for films and books, so they belong to nobody
private const val EMMA = "+447700900142"
private const val EMMA_WORK = "+447700900176"
private const val OSCAR = "+447700900187"
private const val MUM = "+447700900115"
private const val LEO = "+447700900163"
private const val DENTIST = "+447700900121"
private const val NOBODY = "+447700900129"

// As on a phone where everything is allowed, or the pages would have a notice about it
@Implements(NotificationManager::class)
class AllowedNotifications : ShadowNotificationManager() {
    @Implementation(minSdk = 34)
    fun canUseFullScreenIntent(): Boolean = true
}

private fun installMadeUpPhone(): PhoneApp {
    val app = installPhone(country = "gb")
    FakeContacts.all = listOf(
        FakeContact(1, "emma", "Emma", EMMA, 2, 1),
        FakeContact(1, "emma", "Emma", EMMA_WORK, 3, 1),
        FakeContact(2, "oscar", "Oscar", OSCAR, 2, 0),
        FakeContact(3, "mum", "Mum", MUM, 1, 1),
        FakeContact(4, "leo", "Leo", LEO, 2, 0),
        FakeContact(5, "dentist", "Dentist", DENTIST, 3, 0),
    )
    // Always the same times, so the pictures don't change with each build. Today only what is over already.
    fun at(daysAgo: Long, hour: Int, minute: Int) = LocalDate.now().minusDays(daysAgo).atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    FakeHistory.add(OSCAR, Calls.MISSED_TYPE, at(1, 18, 42), isNew = true)
    FakeHistory.add(EMMA, Calls.INCOMING_TYPE, at(1, 17, 5), 254)
    FakeHistory.add(EMMA_WORK, Calls.OUTGOING_TYPE, at(1, 16, 58), 12)
    FakeHistory.add(MUM, Calls.OUTGOING_TYPE, at(2, 19, 30), 1267)
    FakeHistory.add(NOBODY, Calls.MISSED_TYPE, at(3, 11, 12))
    FakeHistory.add(LEO, Calls.INCOMING_TYPE, at(4, 14, 20), 96)
    FakeHistory.add("", Calls.REJECTED_TYPE, at(5, 9, 3))
    FakeHistory.add(DENTIST, Calls.OUTGOING_TYPE, at(6, 10, 31), 143)
    FakeHistory.add(EMMA, Calls.OUTGOING_TYPE, at(8, 20, 15), 1832)
    FakeHistory.add(EMMA, Calls.MISSED_TYPE, at(9, 12, 40))
    return app
}

private fun AndroidComposeTestRule<*, out ComponentActivity>.waitForText(text: String) = waitUntil(20_000) {
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
    onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
}

private fun AndroidComposeTestRule<*, out ComponentActivity>.picture(name: String) {
    waitForIdle()
    val file = File(System.getProperty("screenshots")!!, "readme-$name.png").apply { parentFile!!.mkdirs() }
    runOnUiThread {
        val view = activity.window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

// Makes the pages for docs/pictures/make.py: the real app, with made-up people and calls
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], shadows = [AllowedNotifications::class], qualifiers = "w360dp-h740dp-xhdpi")
class ReadmeTest {
    @get:Rule(order = 0)
    val phone = object : ExternalResource() {
        override fun before() {
            installMadeUpPhone()
        }
    }

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `list, one number and dial pad`() {
        rule.waitForText("Dentist")
        rule.picture("calls")
        // The second row is Emma
        rule.onAllNodesWithContentDescription("Details")[1].performClick()
        rule.waitForText("4:14")
        rule.picture("number")
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithContentDescription("Dial pad").performClick()
        // "Mum" on the keys
        for (key in "686") rule.onNodeWithContentDescription("$key").performClick()
        rule.waitForText("Mum")
        rule.picture("dial")
    }

    @Test
    fun `settings in the light theme`() {
        rule.runOnUiThread { (rule.activity.application as PhoneApp).settings.light = true }
        rule.onNodeWithContentDescription("Menu").performClick()
        rule.onNodeWithText("Settings").performClick()
        rule.waitForText("Who may ring")
        rule.picture("settings")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], shadows = [AllowedNotifications::class], qualifiers = "w360dp-h740dp-xhdpi")
class ReadmeCallTest {
    private lateinit var line: FakeLine

    @get:Rule(order = 0)
    val phone = object : ExternalResource() {
        override fun before() {
            val app = installMadeUpPhone()
            line = FakeLine(Info(1, Phase.RINGING, EMMA, isIncoming = true, canDeclineWithText = true, canHold = true), app.calls)
            app.calls.add(line)
        }
    }

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<CallActivity>()

    @Test
    fun `ringing and talking`() {
        rule.waitForText("Emma")
        rule.picture("ringing")
        rule.runOnUiThread {
            val app = rule.activity.application as PhoneApp
            val ear = Way(WayKind.EAR, "1")
            app.calls.heard(Sound(false, ear, listOf(ear, Way(WayKind.SPEAKER, "8"))))
            line.info = line.info.copy(phase = Phase.ACTIVE, since = System.currentTimeMillis() - 134_000)
            app.calls.changed()
        }
        rule.waitForText("2:1")
        rule.onAllNodesWithText("Hang up").onFirst().assertExists()
        rule.picture("talking")
    }
}
