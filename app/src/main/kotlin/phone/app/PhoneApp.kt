package phone.app

import android.app.Application
import android.app.role.RoleManager
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import phone.app.calls.Calls
import phone.app.calls.Notifications
import phone.app.calls.ReminderReceiver
import phone.app.data.Contacts
import phone.app.data.Dialing
import phone.app.data.History
import phone.app.data.HistoryFile
import phone.app.data.Numbers
import phone.app.data.Reminders
import phone.app.data.Settings
import phone.app.data.Sims

class PhoneApp : Application() {
    // Work that goes on when a screen is left or the phone is rotated
    // A mistake in it ends that work, never the app: there may be a call going on.
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, e -> Log.e("Phone", "Something went wrong", e) })
    val calls = Calls()

    // Each one only when it is needed: Android may start this app for a call, and then nothing should be in the way
    val settings by lazy { Settings(this) }
    val numbers by lazy { Numbers(this) }
    val contacts by lazy { Contacts(this, scope, numbers) }
    val history by lazy { History(this, scope, numbers) }
    val reminders by lazy { Reminders(this, settings, numbers, history) }
    val historyFile by lazy { HistoryFile(this, scope, history) }
    val sims by lazy { Sims(this) }
    val dialing by lazy { Dialing(this, settings, numbers, sims) }
    val notifications by lazy { Notifications(this) }

    // Only one app at a time can be the phone app. Not available on tablets that can't call.
    val isPhoneApp get() = getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_DIALER) == true

    // What was written down about a number, empty if nothing. Also asked for while it rings, so it never throws.
    fun noteOf(number: String): String = try {
        if (number.isEmpty()) "" else settings.note(numbers.key(number))
    } catch (e: RuntimeException) {
        Log.w("Phone", "No note", e)
        ""
    }

    private fun vibrate() {
        try {
            if (!settings.vibratesWhenAnswered) return
            val vibrator = getSystemService(Vibrator::class.java) ?: return
            val effect = VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_COMMUNICATION_REQUEST))
            else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING).build())
            }
        } catch (e: RuntimeException) {
            Log.w("Phone", "No vibration", e)
        }
    }

    // The missed calls are on the screen, so nobody has to be told about them any more
    fun seen() {
        scope.launch(Dispatchers.IO) { history.markSeen() }
    }

    override fun onCreate() {
        super.onCreate()
        calls.beginsWithSpeaker = { settings.beginsWithSpeaker }
        calls.onAnswered = ::vibrate
        calls.later = { what ->
            scope.launch(Dispatchers.Main) {
                delay(1_000)
                what()
            }
        }
        // Later: the app may have been started for a call
        scope.launch(Dispatchers.Main) { ReminderReceiver.check(this@PhoneApp) }
    }
}
