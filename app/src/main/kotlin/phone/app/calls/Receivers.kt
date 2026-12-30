package phone.app.calls

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.TelecomManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import phone.app.PhoneApp
import phone.app.data.Dialed
import phone.app.data.Reminder

private const val HOUR = 60 * 60_000L

// The buttons of the notifications. It runs in the app that has the calls, so they work without any page.
class ButtonReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as PhoneApp
        when (intent.action) {
            END -> app.calls.end(intent.getIntExtra(ID, 0))
            ANSWER -> {
                app.calls.answer(intent.getIntExtra(ID, 0))
                // It is open already, except for a silent call. Then Android may refuse, and the notification leads there.
                app.calls.showPage()
            }
            AGAIN -> app.notifications.showAgain()
            MUTE -> app.calls.mute(!app.calls.sound.isMuted)
            SPEAKER -> app.calls.turnSpeaker()
            CALL_REMINDED -> intent.data?.schemeSpecificPart?.let {
                if (app.dialing.call(it) == Dialed.DONE) app.notifications.forgetReminder(it)
            }
            LATER -> intent.data?.schemeSpecificPart?.let {
                app.notifications.forgetReminder(it)
                app.reminders.set(it, System.currentTimeMillis() + HOUR)
            }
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
        const val ANSWER = "answer"
        const val AGAIN = "again"
        const val MUTE = "mute"
        const val SPEAKER = "speaker"
        const val CALL = "call"
        const val CALL_REMINDED = "callReminded"
        const val LATER = "later"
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

// The time of a reminder has come, or the phone was turned on
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as PhoneApp
        val due = takeDue(app)
        if (due.isNotEmpty()) later(app) { show(app, due) }
    }

    companion object {
        // Also when the app starts: Android drops the alarms of an app that was stopped in its settings
        fun check(app: PhoneApp) {
            val due = takeDue(app)
            if (due.isNotEmpty()) app.scope.launch(Dispatchers.IO) { show(app, due) }
        }

        // On the main thread, so nothing else changes the list meanwhile. It also sets the alarm for the next one.
        // What can't be shown now stays in the list, until notifications are on and the app is opened.
        private fun takeDue(app: PhoneApp): List<Reminder> = when {
            app.reminders.all.isEmpty() -> emptyList()
            app.notifications.canRemind -> app.reminders.takeDue(System.currentTimeMillis())
            else -> emptyList<Reminder>().also { app.reminders.plan(System.currentTimeMillis()) }
        }

        private fun show(app: PhoneApp, due: List<Reminder>) {
            for (one in due) try {
                if (!app.reminders.isDone(one)) app.notifications.remind(one.number)
            } catch (e: RuntimeException) {
                Log.e("Phone", "Could not show a reminder", e)
            }
        }
    }
}

// Android waits about ten seconds for it
private fun BroadcastReceiver.later(app: PhoneApp, work: () -> Unit) {
    // null: not called by Android
    val wait: BroadcastReceiver.PendingResult? = goAsync()
    app.scope.launch(Dispatchers.IO) {
        try {
            work()
        } catch (e: RuntimeException) {
            Log.e("Phone", "Could not show a notification", e)
        } finally {
            wait?.finish()
        }
    }
}
