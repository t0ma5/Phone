package phone.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.telephony.PhoneNumberUtils
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import phone.app.data.digits
import phone.app.ui.AppScreens
import phone.app.ui.AppTheme

// What the app was opened with. A new one each time, so the same number can come twice.
// number: for the dial pad, null = the list of calls. Never called without a press.
// isReminder: asks when to be reminded of that number
class Start(val number: String?, val isReminder: Boolean = false)

// token: that of the settings. With it the page was opened by a notification of this app.
fun readStart(intent: Intent, token: String): Start? = when {
    intent.action == MainActivity.REMIND -> if (intent.getStringExtra(MainActivity.TOKEN) != token) null else Start(digits(intent.data?.schemeSpecificPart.orEmpty()).take(100), isReminder = true)
    intent.data?.scheme.equals("tel", ignoreCase = true) -> Start(digits(PhoneNumberUtils.convertKeypadLettersToDigits(intent.data?.schemeSpecificPart.orEmpty())).take(100))
    intent.action == Intent.ACTION_DIAL -> Start("")
    intent.action == Intent.ACTION_VIEW -> Start(null)
    else -> null
}

class MainActivity : ComponentActivity() {
    private val app get() = application as PhoneApp
    private var start by mutableStateOf<Start?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setBars(app.settings.light)
        // Put together again by Android: what it was opened with is long done
        if (savedInstanceState == null) read(intent)
        setContent {
            LaunchedEffect(app.settings.light) { setBars(app.settings.light) }
            AppTheme(app.settings.light) {
                AppScreens(app, start) { if (start === it) start = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        read(intent)
    }

    private fun read(intent: Intent) {
        // Opened from the list of recent apps: that was then
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val next = readStart(intent, app.settings.token) ?: return
        start = next
        // From the notification of a reminder on Android 11, which can't close itself
        if (!next.isReminder && !next.number.isNullOrEmpty()) app.notifications.forgetReminder(next.number)
    }

    companion object {
        const val REMIND = "remind"
        const val TOKEN = "token"
    }

    private fun setBars(light: Boolean) {
        val transparent = Color.TRANSPARENT
        val style = if (light) SystemBarStyle.light(transparent, transparent) else SystemBarStyle.dark(transparent)
        enableEdgeToEdge(style, style)
    }
}
