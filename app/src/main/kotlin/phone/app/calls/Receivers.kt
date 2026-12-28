package phone.app.calls

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.TelecomManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import phone.app.PhoneApp

// The buttons of the notifications. It runs in the app that has the calls, so they work without any page.
class ButtonReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as PhoneApp
        when (intent.action) {
            END -> app.calls.end(intent.getIntExtra(ID, 0))
            AGAIN -> app.notifications.showAgain()
            CALL -> {
                intent.data?.schemeSpecificPart?.let { app.dialing.call(it) }
                seen(app)
            }
            SEEN -> seen(app)
        }
    }

    private fun seen(app: PhoneApp) = later(app) { app.history.markSeen() }

    companion object {
        const val END = "end"
        const val AGAIN = "again"
        const val CALL = "call"
        const val SEEN = "seen"
        const val ID = "id"
    }
}

// Because of this one Android doesn't show missed calls itself. Also called with 0 when they were seen.
class MissedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION) return
        val app = context.applicationContext as PhoneApp
        val count = intent.getIntExtra(TelecomManager.EXTRA_NOTIFICATION_COUNT, 0)
        val number = intent.getStringExtra(TelecomManager.EXTRA_NOTIFICATION_PHONE_NUMBER)
        later(app) {
            if (count == 0) {
                app.notifications.missed(emptyList(), 0)
                return@later
            }
            val missed = app.history.missed()
            // The history can be a moment behind, or this app has no access to it
            if (missed.isEmpty()) app.notifications.missed(listOf(number.orEmpty()), System.currentTimeMillis())
            else app.notifications.missed(missed.map { it.number }, missed.first().date)
        }
    }
}

// Android waits about ten seconds for it
private fun BroadcastReceiver.later(app: PhoneApp, work: () -> Unit) {
    val wait = goAsync()
    app.scope.launch(Dispatchers.IO) {
        try {
            work()
        } catch (e: RuntimeException) {
            Log.e("Phone", "Could not tell about missed calls", e)
        } finally {
            wait.finish()
        }
    }
}
