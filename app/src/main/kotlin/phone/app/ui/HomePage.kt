// The first page: calls and favorites
package phone.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.LocalDate
import phone.app.PhoneApp
import phone.app.R
import phone.app.data.Entry
import phone.app.data.Filter
import phone.app.data.Group as CallGroup
import phone.app.data.Kind
import phone.app.data.Person
import phone.app.data.group
import phone.app.data.together

private enum class Tab { CALLS, FAVORITES }

private val filterNames = mapOf(
    Filter.ALL to R.string.filter_all,
    Filter.MISSED to R.string.filter_missed,
    Filter.INCOMING to R.string.filter_incoming,
    Filter.OUTGOING to R.string.filter_outgoing,
    Filter.BLOCKED to R.string.filter_blocked,
)

@Composable
fun HomePage(app: PhoneApp, access: Access, messages: Messages, caller: Caller, open: (Place) -> Unit) {
    val resources = LocalResources.current
    val history = app.history
    var tab by rememberSaveable { mutableStateOf(Tab.CALLS) }
    var isFiltering by remember { mutableStateOf(false) }
    // null: nothing is being selected
    var chosen by remember { mutableStateOf<Set<Long>?>(null) }
    val cantOpen = stringResource(R.string.cant_open)
    val deleteFailed = stringResource(R.string.delete_failed)

    val entries = history.entries
    val hidden = history.hidden
    val groups = remember(entries, hidden) { entries?.let { all -> group(all.filterNot { it.id in hidden }, app.numbers::key) } }
    // One that is gone meanwhile can't stay selected
    val selected = chosen?.let { some -> groups.orEmpty().filter { it.first.id in some } }

    LaunchedEffect(entries, access.canReadContacts) { app.contacts.load(entries.orEmpty().map { it.number }) }

    // Whoever looks at the list has seen the missed calls
    LifecycleResumeEffect(tab, entries) {
        if (tab == Tab.CALLS && access.isPhoneApp && entries?.any { it.kind == Kind.MISSED } == true) app.seen()
        onPauseOrDispose { }
    }

    fun delete(calls: List<CallGroup>) {
        chosen = null
        val ids = calls.flatMap { it.ids }
        messages.showDeleted(app, ids, resources.getQuantityString(R.plurals.calls_deleted, ids.size, ids.size), deleteFailed)
    }

    if (isFiltering) {
        ActionBox(stringResource(R.string.filter), null, { isFiltering = false }, listOf(Action(stringResource(R.string.cancel)) { isFiltering = false })) {
            Column {
                for ((filter, name) in filterNames) {
                    BoxRow(stringResource(name) + if (filter == history.filter) "  •" else "", null) {
                        isFiltering = false
                        tab = Tab.CALLS
                        history.show(filter)
                    }
                }
            }
        }
    }

    BackHandler(selected != null) { chosen = null }
    BackHandler(selected == null && history.filter != Filter.ALL) { history.show(Filter.ALL) }
    Column(Modifier.fillMaxSize().statusBarsPadding().besideCutout()) {
        if (selected != null) {
            SelectionRow(pluralStringResource(R.plurals.selected, selected.size, selected.size), stringResource(R.string.cancel), { chosen = null }) {
                if (selected.isNotEmpty()) IconAction(R.drawable.ic_delete, stringResource(R.string.delete), { delete(selected) })
            }
        } else {
            TitleRow(stringResource(R.string.app_name), if (history.filter == Filter.ALL) null else stringResource(filterNames.getValue(history.filter))) {
                IconAction(R.drawable.ic_search, stringResource(R.string.search), { open(Place.Find) })
                IconAction(R.drawable.ic_keypad, stringResource(R.string.dial_pad), { open(Place.Dial()) })
                MenuAction(R.drawable.ic_more, stringResource(R.string.menu)) {
                    listOfNotNull(
                        if (tab == Tab.CALLS && !groups.isNullOrEmpty()) Choice(R.string.select) { chosen = emptySet() } else null,
                        if (access.canRead) Choice(R.string.filter) { isFiltering = true } else null,
                        Choice(R.string.contacts) {
                            if (!app.open(Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI))) messages.show(cantOpen)
                        },
                        Choice(R.string.settings) { open(Place.Settings) },
                    )
                }
            }
            Tabs(listOf(Tab.CALLS to stringResource(R.string.calls), Tab.FAVORITES to stringResource(R.string.favorites)), tab) { tab = it }
            when {
                !access.isPhoneApp && access.canRead -> Notice(stringResource(R.string.not_phone_app), Action(stringResource(R.string.change)) { access.needPhoneApp() })
                access.isPhoneApp && !access.canNotify -> Notice(
                    stringResource(R.string.no_notifications),
                    Action(stringResource(R.string.turn_on)) { app.open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName)) },
                )
                // Only Android 14 and up can say no here, so the page is there
                access.isPhoneApp && !access.canFillScreen -> Notice(
                    stringResource(R.string.no_full_screen),
                    Action(stringResource(R.string.turn_on)) { app.open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.fromParts("package", app.packageName, null))) },
                )
            }
        }
        when (tab) {
            Tab.CALLS -> CallList(app, access, groups, selected, caller, open, isFiltered = history.filter != Filter.ALL) { id, start ->
                chosen = when {
                    start -> setOf(id)
                    id in chosen.orEmpty() -> chosen.orEmpty() - id
                    else -> chosen.orEmpty() + id
                }
            }
            Tab.FAVORITES -> Favorites(app, access, caller, open)
        }
    }
}

// With "Undo". When the time is over they are deleted for good.
fun Messages.showDeleted(app: PhoneApp, ids: List<Long>, text: String, failed: String) {
    app.history.hide(ids)
    show(text, { app.history.unhide(ids) }) {
        app.history.delete(ids) { isGone -> if (!isGone) show(failed) }
    }
}

@Composable
private fun CallList(
    app: PhoneApp, access: Access, groups: List<CallGroup>?, selected: List<CallGroup>?, caller: Caller, open: (Place) -> Unit, isFiltered: Boolean, onSelect: (Long, Boolean) -> Unit,
) {
    when {
        !access.canRead -> EmptyStart(
            stringResource(R.string.start_text),
            Action(stringResource(R.string.make_phone_app)) { access.needPhoneApp() },
            Action(stringResource(R.string.only_look)) { access.askToRead() },
        )
        groups == null -> {}
        groups.isEmpty() -> Empty(stringResource(if (isFiltered) R.string.none_of_these else R.string.no_calls))
        else -> {
            val today = LocalDate.now()
            LazyColumn(Modifier.page(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
                itemsIndexed(groups, { _, group -> group.first.id }) { index, group ->
                    // Before the end is reached
                    if (index >= groups.size - 20) LaunchedEffect(app.history.entries?.size) { app.history.more() }
                    val entry = group.first
                    val name = nameOf(app, entry.number)
                    CallRow(
                        name = name + if (group.entries.size > 1) " (${group.entries.size})" else "",
                        note = noteOf(app, entry),
                        isBright = entry.kind == Kind.MISSED,
                        time = shortTime(entry.date, today, stringResource(R.string.yesterday)),
                        selected = selected?.any { it.first.id == entry.id },
                        onClick = {
                            when {
                                selected != null -> onSelect(entry.id, false)
                                // Nobody can call back a hidden number
                                entry.number.isEmpty() -> open(Place.Number(""))
                                else -> caller.tap(name, entry.number, entry.sim)
                            }
                        },
                        onHold = { onSelect(entry.id, true) },
                        onDetails = { open(Place.Number(entry.number)) },
                    )
                }
            }
        }
    }
}

@Composable
fun nameOf(app: PhoneApp, number: String): String = if (number.isEmpty()) stringResource(R.string.hidden_number) else app.contacts.name(number)

// "Missed · Mobile · Telia". The number itself if the contact has several.
@Composable
private fun noteOf(app: PhoneApp, entry: Entry): String {
    val known = app.contacts.known(entry.number)
    return listOfNotNull(
        stringResource(wordOf(entry.kind)),
        known?.kind?.ifEmpty { null },
        if (known != null && known.contact in app.contacts.several) together(app.numbers.pretty(entry.number)) else null,
        if (app.sims.areSeveral) app.sims.find(entry.sim)?.name else null,
    ).joinToString(" · ")
}

fun wordOf(kind: Kind) = when (kind) {
    Kind.INCOMING -> R.string.kind_incoming
    Kind.OUTGOING -> R.string.kind_outgoing
    Kind.MISSED -> R.string.kind_missed
    Kind.DECLINED -> R.string.kind_declined
    Kind.BLOCKED -> R.string.kind_blocked
    Kind.ELSEWHERE -> R.string.kind_elsewhere
    Kind.VOICEMAIL -> R.string.kind_voicemail
}

// Also for the search and the dial pad. selected: null while nothing can be selected.
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CallRow(
    name: String,
    note: String?,
    onClick: () -> Unit,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
    isBright: Boolean = false,
    time: String? = null,
    selected: Boolean? = null,
    onHold: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val react = if (selected == null) {
        Modifier.combinedClickable(onClickLabel = stringResource(R.string.call), onLongClickLabel = if (onHold == null) null else stringResource(R.string.select), onLongClick = onHold, onClick = onClick)
    } else {
        Modifier.toggleable(selected, role = Role.Checkbox) { onClick() }
    }
    Column(modifier.fillMaxWidth()) {
        HorizontalDivider(Modifier.padding(horizontal = SidePadding), color = colors.outlineVariant)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).then(react).heightIn(min = 56.dp).padding(start = SidePadding, end = 8.dp).padding(vertical = 12.dp),
                Arrangement.spacedBy(14.dp),
            ) {
                if (selected != null) Square(selected, Modifier.padding(top = 3.dp))
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                    Text(name, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    if (!note.isNullOrEmpty()) {
                        Text(note, color = if (isBright) colors.onSurface else colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (time != null) Caps(time, Modifier.padding(top = 4.dp), MaterialTheme.typography.labelSmall, if (isBright) colors.onSurface else colors.onSurfaceVariant)
            }
            if (selected == null) IconAction(R.drawable.ic_info, stringResource(R.string.details), onDetails, Modifier.padding(end = 8.dp))
        }
    }
}

@Composable
private fun Favorites(app: PhoneApp, access: Access, caller: Caller, open: (Place) -> Unit) {
    val people = app.contacts.people
    val favorites = remember(people) { people?.filter { it.isStarred }?.groupBy { it.contact }?.values?.toList() }
    // Whose number is being asked for
    var asked by remember { mutableStateOf<List<Person>?>(null) }
    asked?.let { numbers ->
        NumberBox(app, numbers, { asked = null }) { person, always ->
            asked = null
            if (always) app.settings.setNumberFor(person.key, app.numbers.key(person.number))
            caller.call(person.number)
        }
    }
    when {
        !access.canReadContacts -> EmptyStart(stringResource(R.string.no_favorites), Action(stringResource(R.string.allow_contacts)) { access.askContacts() })
        favorites == null -> {}
        favorites.isEmpty() -> Column(Modifier.page(), horizontalAlignment = Alignment.CenterHorizontally) {
            Empty(stringResource(R.string.no_favorites))
            Text(stringResource(R.string.no_favorites_text), Modifier.padding(horizontal = SidePadding), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        else -> LazyColumn(Modifier.page(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
            items(favorites, { it.first().contact }) { numbers ->
                val usual = usualOf(app, numbers)
                CallRow(
                    name = numbers.first().name,
                    note = if (usual == null) numbers.joinToString(" · ") { it.kind } else noteOf(app, usual),
                    onClick = { if (usual != null) caller.tap(usual.name, usual.number) else asked = numbers },
                    onDetails = { open(Place.Number((usual ?: numbers.first()).number)) },
                )
            }
        }
    }
}

// The one to call without asking: chosen here before, or marked in the contacts, or the only one
fun usualOf(app: PhoneApp, numbers: List<Person>): Person? {
    val chosen = app.settings.numberFor(numbers.first().key)
    return numbers.firstOrNull { app.numbers.key(it.number) == chosen } ?: numbers.firstOrNull { it.isUsual } ?: numbers.singleOrNull()
}

@Composable
private fun NumberBox(app: PhoneApp, numbers: List<Person>, onClose: () -> Unit, onChoose: (Person, Boolean) -> Unit) {
    var always by remember { mutableStateOf(false) }
    ActionBox(stringResource(R.string.which_number), numbers.first().name, onClose, listOf(Action(stringResource(R.string.cancel), onClick = onClose))) {
        Column {
            for (person in numbers) BoxRow(app.numbers.pretty(person.number), person.kind.ifEmpty { null }) { onChoose(person, always) }
            CheckRow(stringResource(R.string.always_number), always) { always = it }
        }
    }
}

@Composable
fun CheckRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange).heightIn(min = 48.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Square(checked)
        Text(text, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
    }
}
