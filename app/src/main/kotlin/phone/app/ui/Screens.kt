// Which page is shown, and what all pages share
package phone.app.ui

import android.content.Intent
import android.content.res.Resources
import android.telecom.PhoneAccountHandle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import phone.app.CallActivity
import phone.app.PhoneApp
import phone.app.R
import phone.app.Start
import phone.app.calls.Phase
import phone.app.data.Dialed
import phone.app.data.canRemindOf

sealed interface Place {
    data object Home : Place

    // number: what is typed in already. visit: a new one each time another app opens it, so what was typed before is gone.
    data class Dial(val number: String = "", val visit: Long = 0) : Place

    // Empty: the hidden callers
    data class Number(val number: String) : Place

    data object Find : Place

    data object Settings : Place

    data object Speed : Place

    data object Replies : Place

    data object Licences : Place

    // number: one of them
    data class Series(val number: String = "") : Place
}

private val PlaceSaver = listSaver<List<Place>, String>(
    save = { places ->
        places.map {
            when (it) {
                Place.Home -> "home"
                is Place.Dial -> "dial ${it.visit} ${it.number}"
                is Place.Number -> "number ${it.number}"
                Place.Find -> "find"
                Place.Settings -> "settings"
                Place.Speed -> "speed"
                Place.Replies -> "replies"
                Place.Licences -> "licences"
                is Place.Series -> "series ${it.number}"
            }
        }
    },
    restore = { names ->
        names.map { name ->
            val rest = name.substringAfter(' ', "")
            when (name.substringBefore(' ')) {
                "dial" -> Place.Dial(rest.substringAfter(' ', ""), rest.substringBefore(' ').toLongOrNull() ?: 0)
                "number" -> Place.Number(rest)
                "find" -> Place.Find
                "settings" -> Place.Settings
                "speed" -> Place.Speed
                "replies" -> Place.Replies
                "licences" -> Place.Licences
                "series" -> Place.Series(rest)
                else -> Place.Home
            }
        }
    },
)

// before: the SIM card of the last call
class Asked(val name: String, val number: String, val before: String)

// Calls a number and says so if it doesn't work. sim: chosen for this call. before: the SIM card of the last call.
class Caller(private val app: PhoneApp, private val access: Access, private val messages: Messages, private val resources: Resources) {
    // Shown by CallerBoxes
    var asked by mutableStateOf<Asked?>(null)
    var reminding by mutableStateOf<String?>(null)

    // For a tap on a row, which can be a slip. Asks first if that is turned on.
    fun tap(name: String, number: String, before: String = "") {
        if (app.settings.asksFirst) asked = Asked(name, number, before) else call(number, before = before)
    }

    fun remind(number: String) {
        if (!canRemindOf(number)) return
        if (app.notifications.canRemind) reminding = number else messages.show(resources.getString(R.string.needs_notifications))
    }

    fun setReminder(number: String, at: Long) {
        val before = app.reminders.find(number)
        app.reminders.set(number, at)
        app.notifications.forgetReminder(number)
        messages.show(resources.getString(R.string.reminder_set, clock(at)), { if (before == null) app.reminders.remove(number) else app.reminders.set(number, before.at) })
    }

    fun call(number: String, sim: PhoneAccountHandle? = null, before: String = "") = tell(app.dialing.call(number, sim, before))

    fun voicemail() = tell(app.dialing.voicemail())

    private fun tell(result: Dialed) {
        when (result) {
            Dialed.DONE -> {}
            Dialed.NOT_ALLOWED -> if (access.needPhoneApp()) access.askToCall()
            Dialed.FAILED -> messages.show(resources.getString(R.string.call_failed))
        }
    }
}

@Composable
fun AppScreens(app: PhoneApp, start: Start?, onStarted: (Start) -> Unit) {
    val access = rememberAccess(app)
    val messages = rememberMessages()
    val resources = LocalResources.current
    val caller = remember(access, messages, resources) { Caller(app, access, messages, resources) }
    val saved = rememberSaveableStateHolder()
    var places by rememberSaveable(stateSaver = PlaceSaver) { mutableStateOf(listOf<Place>(Place.Home)) }

    fun keyOf(index: Int) = "$index ${places[index]}"

    // What was typed or chosen on a page that is closed must not turn up on the next one
    fun change(next: List<Place>) {
        for (index in places.indices) if (places[index] != next.getOrNull(index)) saved.removeState(keyOf(index))
        places = next
    }

    fun open(place: Place) {
        // Not twice on top of each other when pressed twice
        if (places.last() != place) change(places + place)
    }
    fun back() {
        if (places.size > 1) change(places.dropLast(1))
    }

    LaunchedEffect(start) {
        if (start == null) return@LaunchedEffect
        if (start.isReminder && !start.number.isNullOrEmpty()) {
            app.contacts.load(listOf(start.number))
            caller.remind(start.number)
        }
        change(if (start.number == null || start.isReminder) listOf(Place.Home) else listOf(Place.Home, Place.Dial(start.number, System.currentTimeMillis())))
        onStarted(start)
    }

    // The app is left: "Undo" can't be pressed any more
    LifecycleStartEffect(messages) {
        messages.isLeft = false
        onStopOrDispose {
            messages.isLeft = true
            messages.clear()
        }
    }

    val outcome = app.historyFile.outcome
    LaunchedEffect(outcome) {
        if (outcome == null) return@LaunchedEffect
        val done = outcome.done
        messages.show(
            when {
                done == null -> resources.getString(if (outcome.isImport) R.string.import_failed else R.string.export_failed)
                !outcome.isImport -> resources.getQuantityString(R.plurals.exported, done, done)
                else -> listOfNotNull(
                    resources.getQuantityString(R.plurals.imported, done, done),
                    if (outcome.known > 0) resources.getString(R.string.imported_known, outcome.known) else null,
                ).joinToString(". ")
            },
        )
        app.historyFile.outcome = null
    }

    CallerBoxes(app, caller)
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize()) {
            val isOnPhone = app.calls.isOnPhone
            if (isOnPhone) OngoingRow(app)
            Box(if (isOnPhone) Modifier.weight(1f).consumeWindowInsets(WindowInsets.statusBars) else Modifier.weight(1f)) {
                BackHandler(places.size > 1) { back() }
                // Pages below keep where they were scrolled to
                saved.SaveableStateProvider(keyOf(places.lastIndex)) {
                    when (val place = places.last()) {
                        Place.Home -> HomePage(app, access, messages, caller, ::open)
                        is Place.Dial -> DialPage(app, access, messages, caller, place.number, ::open, ::back)
                        is Place.Number -> NumberPage(app, access, messages, caller, place.number, ::open, ::back)
                        Place.Find -> FindPage(app, caller, ::open, ::back)
                        Place.Settings -> SettingsPage(app, access, messages, ::open, ::back)
                        Place.Speed -> SpeedPage(app, access, ::back)
                        Place.Replies -> RepliesPage(app, ::back)
                        Place.Licences -> LicencesPage(::back)
                        is Place.Series -> SeriesPage(app, access, messages, place.number, ::back)
                    }
                }
            }
        }
        MessageBar(messages, Modifier.align(Alignment.BottomCenter))
    }
}

// On all pages while there is a call, so there is always a way back to it
@Composable
private fun OngoingRow(app: PhoneApp) {
    val main = app.calls.picked.main ?: return
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(main.number) { app.contacts.load(listOf(main.number)) }
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .clickable(role = Role.Button) { app.open(Intent(app, CallActivity::class.java)) }
            .heightIn(min = 48.dp)
            .padding(horizontal = SidePadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.call_with_name, nameOf(app, main)), Modifier.weight(1f).padding(end = 12.dp),
            colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            if (main.phase == Phase.ACTIVE) lengthSince(main.since) else stringResource(wordOf(main)),
            color = colors.onSurface, style = MaterialTheme.typography.bodyMedium,
        )
    }
    HorizontalDivider(color = colors.onSurface)
}
