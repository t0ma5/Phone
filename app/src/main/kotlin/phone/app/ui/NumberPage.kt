// All calls with one person, and what can be done with the number
package phone.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import phone.app.PhoneApp
import phone.app.R
import phone.app.data.Entry
import phone.app.data.Kind
import phone.app.data.block
import phone.app.data.canRemindOf
import phone.app.data.isBlocked

// number: empty for the hidden callers
@Composable
fun NumberPage(app: PhoneApp, access: Access, messages: Messages, caller: Caller, number: String, openPage: (Place) -> Unit, back: () -> Unit) {
    val resources = LocalResources.current
    val page = LocalActivity.current ?: app
    var calls by remember { mutableStateOf<List<Entry>?>(null) }
    var isBlocked by remember { mutableStateOf(false) }
    var isChoosingSim by remember { mutableStateOf(false) }
    var isWriting by rememberSaveable { mutableStateOf(false) }
    // Android doesn't tell when its list of blocked numbers changes
    var again by remember { mutableIntStateOf(0) }

    val known = app.contacts.known(number)
    val people = app.contacts.people
    // All numbers of this person, so the calls are together
    val numbers = remember(number, known, people) {
        if (known == null) listOf(number)
        else (listOf(number) + people.orEmpty().filter { it.contact == known.contact }.map { it.number }).distinctBy(app.numbers::key)
    }
    LaunchedEffect(number, access.canReadContacts) { app.contacts.load(listOf(number)) }
    LaunchedEffect(numbers, app.history.version) { calls = io { app.history.callsWith(numbers) } ?: calls.orEmpty() }
    LaunchedEffect(number, access.isPhoneApp, again) { isBlocked = access.isPhoneApp && io { isBlocked(app, number) } == true }

    val cantOpen = stringResource(R.string.cant_open)
    val deleteFailed = stringResource(R.string.delete_failed)
    val blockFailed = stringResource(R.string.block_failed)
    val blocked = stringResource(R.string.blocked)
    val unblocked = stringResource(R.string.unblocked)
    val willAsk = stringResource(R.string.will_ask)
    val reminderRemoved = stringResource(R.string.reminder_removed)
    val noteRemoved = stringResource(R.string.note_removed)
    val note = app.noteOf(number)
    val reminder = if (number.isEmpty()) null else app.reminders.find(number)

    fun open(intent: Intent) {
        if (!page.open(intent)) messages.show(cantOpen)
    }

    fun setBlocked(on: Boolean, isUndo: Boolean = false) {
        if (!access.needPhoneApp()) return
        // Goes on if the page is left meanwhile
        app.scope.launch {
            val isDone = io { block(app, number, on) } == true
            again++
            when {
                !isDone -> messages.show(blockFailed)
                !isUndo -> messages.show(if (on) blocked else unblocked, { setBlocked(!on, isUndo = true) })
            }
        }
    }

    val shown = calls?.filterNot { it.id in app.history.hidden }
    if (isChoosingSim) SimBox(app, number) { isChoosingSim = false }
    if (isWriting) {
        NoteBox(app, number, { isWriting = false }) { text ->
            isWriting = false
            val key = app.numbers.key(number)
            app.settings.setNote(key, text)
            if (text.isEmpty() && note.isNotEmpty()) messages.show(noteRemoved, { app.settings.setNote(key, note) })
        }
    }

    ToolScreen(nameOf(app, number), back, {
        MenuAction(R.drawable.ic_more, stringResource(R.string.menu)) {
            val contact = people?.firstOrNull { it.contact == known?.contact }?.key
            listOfNotNull(
                if (number.isEmpty()) null else Choice(R.string.copy_number) {
                    app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, number))
                    // Newer versions say it themselves
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) messages.show(app.numbers.pretty(number))
                },
                if (number.isNotEmpty() && app.sims.areSeveral) Choice(R.string.sim_card) { isChoosingSim = true } else null,
                if (contact != null && app.settings.numberFor(contact) != null) Choice(R.string.ask_number) {
                    app.settings.setNumberFor(contact, null)
                    messages.show(willAsk)
                } else null,
                when {
                    !canRemindOf(number) -> null
                    reminder == null -> Choice(R.string.remind_me) { caller.remind(number) }
                    else -> Choice(R.string.remove_reminder) {
                        app.reminders.remove(number)
                        messages.show(reminderRemoved, { app.reminders.set(number, reminder.at) })
                    }
                },
                if (number.isEmpty()) null else Choice(R.string.note) { isWriting = true },
                // The last digits are what differs
                if (known == null && number.count { it.isDigit() } > 7) Choice(R.string.silence_similar) { openPage(Place.Series(app.numbers.pretty(number).trim().dropLast(4).trim())) } else null,
                if (number.isEmpty()) null else Choice(if (isBlocked) R.string.unblock else R.string.block) { setBlocked(!isBlocked) },
                if (shown.isNullOrEmpty()) null else Choice(R.string.delete_calls) {
                    val ids = shown.map { it.id }
                    messages.showDeleted(app, ids, resources.getQuantityString(R.plurals.calls_deleted, ids.size, ids.size), deleteFailed)
                },
            )
        }
    }) {
        LazyColumn(Modifier.page(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
            if (number.isNotEmpty()) {
                item("number") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = SidePadding).padding(top = 12.dp, bottom = 20.dp), Arrangement.spacedBy(16.dp)) {
                        Column {
                            SelectionContainer { Text(app.numbers.pretty(number), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineSmall) }
                            val kind = known?.kind.orEmpty()
                            if (kind.isNotEmpty()) Text(kind, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            if (note.isNotEmpty()) SelectionContainer { Text(note, Modifier.padding(top = 4.dp), MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium) }
                            if (reminder != null) Text(stringResource(R.string.reminder_at, fullTime(reminder.at)), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LineButton(stringResource(R.string.call), { caller.call(number, before = shown?.firstOrNull()?.sim.orEmpty()) }, strong = true)
                            LineButton(stringResource(R.string.message), { open(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))) })
                            if (known != null) {
                                LineButton(stringResource(R.string.contact), { open(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, known.contact))) })
                            } else {
                                LineButton(stringResource(R.string.add_contact), { if (!page.addContact(number)) messages.show(cantOpen) })
                            }
                        }
                    }
                }
            }
            items(shown.orEmpty(), { it.id }) { call -> OneCall(app, call, withNumber = numbers.size > 1) }
        }
    }
}

@Composable
private fun OneCall(app: PhoneApp, call: Entry, withNumber: Boolean) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(Modifier.padding(horizontal = SidePadding), color = colors.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(horizontal = SidePadding, vertical = 12.dp), Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(fullTime(call.date), color = colors.onSurface, style = MaterialTheme.typography.bodyLarge)
                val note = listOfNotNull(
                    stringResource(wordOf(call.kind)),
                    if (withNumber) app.numbers.pretty(call.number) else null,
                    if (app.sims.areSeveral) app.sims.find(call.sim)?.name else null,
                )
                Text(note.joinToString(" · "), color = if (call.kind == Kind.MISSED) colors.onSurface else colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            if (call.seconds > 0) Text(length(call.seconds), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SimBox(app: PhoneApp, number: String, onClose: () -> Unit) {
    val key = app.numbers.key(number)
    val chosen = app.settings.simFor(key)
    fun choose(sim: String?) {
        app.settings.setSimFor(key, sim)
        onClose()
    }
    ActionBox(stringResource(R.string.sim_card), app.numbers.pretty(number), onClose, listOf(Action(stringResource(R.string.cancel), onClick = onClose))) {
        Column {
            BoxRow(stringResource(R.string.sim_usual) + if (chosen == null) "  •" else "", null) { choose(null) }
            for (sim in app.sims.all) BoxRow(sim.name + if (sim.handle.id == chosen) "  •" else "", null) { choose(sim.handle.id) }
        }
    }
}
