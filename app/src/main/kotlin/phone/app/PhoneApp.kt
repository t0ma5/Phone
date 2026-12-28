package phone.app

import android.app.Application
import android.app.role.RoleManager
import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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

    // The missed calls are on the screen, so nobody has to be told about them any more
    fun seen() {
        scope.launch(Dispatchers.IO) { history.markSeen() }
    }

    override fun onCreate() {
        super.onCreate()
        calls.beginsWithSpeaker = { settings.beginsWithSpeaker }
        // Later: the app may have been started for a call
        scope.launch(Dispatchers.Main) { ReminderReceiver.check(this@PhoneApp) }
    }
}
