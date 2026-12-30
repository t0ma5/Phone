// The notification of a call, and the one of missed calls
package phone.app.calls

import android.Manifest.permission.POST_NOTIFICATIONS
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.ServiceCompat
import phone.app.CallActivity
import phone.app.MainActivity
import phone.app.PhoneApp
import phone.app.R

private const val INCOMING = "incoming"
private const val ONGOING = "ongoing"
private const val MISSED = "missed"
private const val REMINDERS = "reminders"
private const val CALL_ID = 1
private const val MISSED_ID = 2
private const val REMINDER_ID = 3

class Notifications(private val app: PhoneApp) {
    private val manager = NotificationManagerCompat.from(app)

    // What is shown right now, so it isn't built again when only something else changed
    private var shown: List<Any?>? = null

    init {
        app.getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                // Android rings, so these make no sound of their own
                channel(INCOMING, R.string.incoming_calls, NotificationManager.IMPORTANCE_HIGH, isQuiet = true),
                channel(ONGOING, R.string.ongoing_calls, NotificationManager.IMPORTANCE_DEFAULT, isQuiet = true),
                channel(MISSED, R.string.missed_calls, NotificationManager.IMPORTANCE_DEFAULT, isQuiet = false),
                channel(REMINDERS, R.string.reminders, NotificationManager.IMPORTANCE_HIGH, isQuiet = false),
            ),
        )
    }

    private fun channel(id: String, name: Int, importance: Int, isQuiet: Boolean) = NotificationChannel(id, app.getString(name), importance).apply {
        if (isQuiet) {
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
    }

    val canShow get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || app.checkSelfPermission(POST_NOTIFICATIONS) == PERMISSION_GRANTED

    // Turned off as a whole, or only this kind
    val canRemind get() = manager.areNotificationsEnabled() && manager.getNotificationChannelCompat(REMINDERS)?.importance != NotificationManager.IMPORTANCE_NONE

    // Android 14 and up can take this away
    val canFillScreen get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || app.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    fun callsAreOver(service: Service) {
        shown = null
        ServiceCompat.stopForeground(service, ServiceCompat.STOP_FOREGROUND_REMOVE)
        manager.cancel(CALL_ID)
    }

    // The user swiped it away, which newer versions of Android don't allow
    fun showAgain() {
        shown = null
        app.calls.onChange()
    }

    fun show(service: Service, calls: Calls) {
        val info = calls.picked.main
        if (info == null) {
            callsAreOver(service)
            return
        }
        // The number is shown at once, the name as soon as it is there
        val name = nameOf(info)
        val now = listOf(info.id, info.phase, info.since, info.isQuiet, name) + if (hasSoundButtons(info)) listOf(calls.sound.isMuted, calls.sound.now?.kind, canTurnSpeaker(calls.sound)) else listOf(info.phase == Phase.RINGING && isLocked(app))
        if (now == shown) return
        shown = now
        try {
            // In the foreground: Android doesn't stop the app then, and wants it for this kind of notification
            ServiceCompat.startForeground(service, CALL_ID, build(info, name, calls.sound, isInForeground = true), ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
        } catch (e: RuntimeException) {
            Log.e("Phone", "Not in the foreground", e)
            try {
                post(CALL_ID, build(info, name, calls.sound, isInForeground = false))
            } catch (e: RuntimeException) {
                Log.e("Phone", "No notification of the call", e)
                shown = null
            }
        }
    }

    private fun nameOf(info: Info): String = when {
        info.isConference -> app.getString(R.string.conference)
        info.isVoicemail -> app.getString(R.string.voicemail)
        info.number.isEmpty() -> app.getString(R.string.hidden_number)
        else -> try {
            app.contacts.load(listOf(info.number)) { app.calls.onChange() }
            app.contacts.name(info.number)
        } catch (e: RuntimeException) {
            Log.w("Phone", "No name", e)
            info.number
        }
    }

    private fun build(info: Info, name: String, sound: Sound, isInForeground: Boolean): Notification {
        val isRinging = info.phase == Phase.RINGING
        // Also after "Silence" or the volume key: the buttons stay at the top of the screen
        val isLoud = isRinging && !info.isQuiet
        val page = PendingIntent.getActivity(app, 0, page(app), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val end = button(ButtonReceiver.END, info.id)
        val person = Person.Builder().setName(name.ifBlank { app.getString(R.string.hidden_number) }).setImportant(true).build()
        val builder = NotificationCompat.Builder(app, if (isLoud) INCOMING else ONGOING)
            .setSmallIcon(R.drawable.ic_call)
            .setContentTitle(name)
            // The note is for whoever wonders whether to answer
            .setContentText(listOf(app.getString(textOf(info)), if (isRinging) app.noteOf(info.number) else "").filter { it.isNotEmpty() }.joinToString(" · "))
            .setContentIntent(page)
            .setDeleteIntent(button(ButtonReceiver.AGAIN, info.id))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(if (isLoud) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_DEFAULT)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setSilent(!isLoud)
            // A second call must come up again, and it is the same notification for Android
            .setOnlyAlertOnce(!isLoud)
        if (info.phase == Phase.ACTIVE && info.since > 0) builder.setWhen(info.since).setShowWhen(true).setUsesChronometer(true)
        if (isLoud) builder.setFullScreenIntent(page, true)
        // Android refuses this look without the foreground, unless it may fill the screen
        if (isInForeground || isLoud) {
            // Answering opens the page too, and only an activity may do that from a notification.
            // On a locked phone Android asks for the PIN before an activity, while it rings.
            val answer = if (isLocked(app)) button(ButtonReceiver.ANSWER, info.id) else PendingIntent.getActivity(app, info.id, page(app).setAction(CallActivity.ANSWER).putExtra(ButtonReceiver.ID, info.id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            builder.setStyle(if (isRinging) NotificationCompat.CallStyle.forIncomingCall(person, end, answer) else NotificationCompat.CallStyle.forOngoingCall(person, end))
        } else {
            builder.addAction(0, app.getString(if (isRinging) R.string.decline else R.string.hang_up), end)
        }
        // Android puts them beside "Hang up". The words say what a press does, because a button can't look pressed there.
        if (hasSoundButtons(info)) {
            builder.addAction(0, app.getString(if (sound.isMuted) R.string.unmute else R.string.mute), button(ButtonReceiver.MUTE, info.id))
            if (canTurnSpeaker(sound)) {
                builder.addAction(0, app.getString(if (sound.now?.kind == WayKind.SPEAKER) R.string.speaker_off else R.string.speaker), button(ButtonReceiver.SPEAKER, info.id))
            }
        }
        return builder.build()
    }

    private fun hasSoundButtons(info: Info) = info.phase == Phase.ACTIVE || info.phase == Phase.DIALING

    private fun canTurnSpeaker(sound: Sound) = sound.ways.size > 1 && sound.ways.any { it.kind == WayKind.SPEAKER }

    private fun textOf(info: Info) = when (info.phase) {
        Phase.RINGING -> if (info.isQuiet) R.string.silent_call else R.string.incoming_call
        Phase.CHOOSING_SIM -> R.string.which_sim
        Phase.DIALING -> R.string.calling
        Phase.HELD -> R.string.on_hold
        Phase.ENDING, Phase.ENDED -> R.string.call_ended
        Phase.ACTIVE -> R.string.ongoing_call
    }

    private fun page(context: Context) = Intent(context, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)

    private fun button(name: String, id: Int) = PendingIntent.getBroadcast(
        app, id, Intent(name, null, app, ButtonReceiver::class.java).putExtra(ButtonReceiver.ID, id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    // numbers: the newest first, empty = hidden. Looks for names: not on the main thread.
    fun missed(numbers: List<String>, date: Long) {
        if (numbers.isEmpty()) {
            manager.cancel(MISSED_ID)
            return
        }
        fun nameOf(number: String) = if (number.isEmpty()) app.getString(R.string.hidden_number) else app.contacts.nameNow(number) ?: app.numbers.pretty(number)
        val open = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setType("vnd.android.cursor.dir/calls").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val builder = NotificationCompat.Builder(app, MISSED)
            .setSmallIcon(R.drawable.ic_call)
            .setContentIntent(PendingIntent.getActivity(app, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .setDeleteIntent(button(ButtonReceiver.SEEN, 0))
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setAutoCancel(true)
            .setWhen(date)
            .setShowWhen(true)
        val people = numbers.distinctBy { app.numbers.key(it) }
        if (numbers.size == 1) {
            builder.setContentTitle(nameOf(numbers.first())).setContentText(app.getString(R.string.missed_call))
        } else {
            builder.setContentTitle(app.resources.getQuantityString(R.plurals.missed_calls, numbers.size, numbers.size)).setContentText(people.take(5).joinToString { nameOf(it) })
        }
        // From one person only: otherwise nobody knows who would be called
        val number = people.singleOrNull().orEmpty()
        if (number.isNotEmpty()) {
            val write = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            builder.addAction(callBack(ButtonReceiver.CALL, number))
            builder.addAction(0, app.getString(R.string.message), PendingIntent.getActivity(app, 0, write, flags))
            builder.addAction(0, app.getString(R.string.remind_me), PendingIntent.getActivity(app, 0, page(MainActivity.REMIND, number).putExtra(MainActivity.TOKEN, app.settings.token), flags))
        }
        post(MISSED_ID, builder.build())
    }

    private fun page(action: String, number: String) = Intent(action, Uri.fromParts("tel", number, null), app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    // Not for anybody who finds the phone: Android asks for the PIN first. Android 11 can't, so there it only fills in the number.
    private fun callBack(action: String, number: String): NotificationCompat.Action {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val press = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.getBroadcast(app, 0, numberButton(action, number), flags)
        else PendingIntent.getActivity(app, 0, page(Intent.ACTION_DIAL, number), flags)
        return NotificationCompat.Action.Builder(0, app.getString(R.string.call_back), press).setAuthenticationRequired(true).build()
    }

    private fun numberButton(action: String, number: String) = Intent(action, Uri.fromParts("tel", number, null), app, ButtonReceiver::class.java)

    // Looks for the name: not on the main thread
    fun remind(number: String) {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val builder = NotificationCompat.Builder(app, REMINDERS)
            .setSmallIcon(R.drawable.ic_call)
            .setContentTitle(app.contacts.nameNow(number) ?: app.numbers.pretty(number))
            .setContentText(app.getString(R.string.reminder_text))
            // Fills in the number
            .setContentIntent(PendingIntent.getActivity(app, 0, page(Intent.ACTION_DIAL, number), flags))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .addAction(callBack(ButtonReceiver.CALL_REMINDED, number))
            .addAction(
                NotificationCompat.Action.Builder(0, app.getString(R.string.in_1_hour), PendingIntent.getBroadcast(app, 0, numberButton(ButtonReceiver.LATER, number), flags))
                    .setAuthenticationRequired(true).build(),
            )
        // One for each number
        post(REMINDER_ID, builder.build(), app.numbers.key(number))
    }

    fun forgetReminder(number: String) = manager.cancel(app.numbers.key(number), REMINDER_ID)

    @SuppressLint("MissingPermission")
    private fun post(id: Int, notification: Notification, tag: String? = null) {
        if (canShow) manager.notify(tag, id, notification)
    }
}
