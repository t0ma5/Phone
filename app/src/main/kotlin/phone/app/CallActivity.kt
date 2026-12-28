package phone.app

import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import phone.app.calls.ButtonReceiver
import phone.app.ui.AppTheme
import phone.app.ui.CallScreens

// The page of a call, also over the lock screen. Always dark: at night it lies next to the bed.
class CallActivity : ComponentActivity() {
    private val app get() = application as PhoneApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val style = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(style, style)
        if (savedInstanceState == null) read(intent)
        setContent {
            AppTheme(light = false) {
                CallScreens(app, isLocked = { getSystemService(KeyguardManager::class.java).isKeyguardLocked }, leave = ::finishAndRemoveTask)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        read(intent)
    }

    // "Answer" in the notification
    private fun read(intent: Intent) {
        if (intent.action == ANSWER) app.calls.answer(intent.getIntExtra(ButtonReceiver.ID, 0))
    }

    override fun onStop() {
        super.onStop()
        // Nothing of it stays in the background after the call
        if (!app.calls.isOnPhone && !isChangingConfigurations) {
            app.calls.ended = null
            finishAndRemoveTask()
        }
    }

    companion object {
        const val ANSWER = "answer"
    }
}
