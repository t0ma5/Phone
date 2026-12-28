// The dial pad, with the people and numbers that fit what is typed. Its keys are also used during a call.
package phone.app.ui

import android.content.ClipboardManager
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.provider.ContactsContract
import android.telecom.PhoneAccountHandle
import android.util.Log
import android.view.HapticFeedbackConstants
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import phone.app.PhoneApp
import phone.app.R
import phone.app.data.Entry
import phone.app.data.Kind
import phone.app.data.Person
import phone.app.data.digits
import phone.app.data.keyLetters
import phone.app.data.matches
import phone.app.data.secretOf
import phone.app.data.together

private const val MOST = 50

// A person, or a number from the history that nobody in the contacts has
class Match(val name: String, val note: String, val number: String, val before: String = "")

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DialPage(app: PhoneApp, access: Access, messages: Messages, caller: Caller, first: String, open: (Place) -> Unit, back: () -> Unit) {
    var number by rememberSaveable { mutableStateOf(first) }
    var areKeysShown by rememberSaveable { mutableStateOf(true) }
    var matches by remember { mutableStateOf<List<Match>>(emptyList()) }
    val list = rememberLazyListState()
    val page = LocalActivity.current ?: app
    val nothing = stringResource(R.string.nothing_to_paste)
    val cantOpen = stringResource(R.string.cant_open)
    val noSpeed = stringResource(R.string.no_speed)
    val people = app.contacts.people
    // Not the list of the first page: that one can be filtered, and has only the newest calls
    var entries by remember { mutableStateOf<List<Entry>>(emptyList()) }
    LaunchedEffect(app.history.version) { entries = io { app.history.read(most = 2000) }.orEmpty() }
    val sims = app.sims.all

    LaunchedEffect(number, people, entries) {
        matches = withContext(Dispatchers.Default) { find(app, number, people.orEmpty(), entries) }
    }
    LaunchedEffect(number) { list.scrollToItem(0) }
    // Whoever scrolls wants to see more of the list
    val isDragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(isDragged) { if (isDragged) areKeysShown = false }

    fun type(key: Char) {
        number += key
        val secret = secretOf(number)
        if (secret != null) {
            number = ""
            app.dialing.openSecret(secret)
        }
    }

    // The empty dial pad brings back the last number, as everywhere
    fun call(sim: PhoneAccountHandle? = null) {
        if (number.isEmpty()) number = entries.firstOrNull { it.kind == Kind.OUTGOING && it.number.isNotEmpty() }?.number.orEmpty()
        else caller.call(number, sim)
    }

    ToolScreen(stringResource(R.string.dial_pad), back, {
        MenuAction(R.drawable.ic_more, stringResource(R.string.menu)) {
            listOfNotNull(
                Choice(R.string.paste) {
                    val copied = app.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(app)?.toString().orEmpty()
                    val found = digits(copied).take(100)
                    if (found.none { it.isDigit() }) messages.show(nothing) else number = found
                },
                if (number.isEmpty()) null else Choice(R.string.add_contact) { if (!page.addContact(number)) messages.show(cantOpen) },
            )
        }
    }) {
        // Held sideways there is only room for the keys or for the list. "Call" is always there.
        val isLow = LocalConfiguration.current.screenHeightDp < 560
        if (!isLow || !areKeysShown) LazyColumn(Modifier.weight(1f).page(), list) {
            items(matches, { "${it.name}\n${it.number}" }) { match ->
                CallRow(match.name, match.note, { caller.tap(match.name, match.number, match.before) }, { open(Place.Number(match.number)) })
            }
        }
        Column((if (isLow && areKeysShown) Modifier.weight(1f) else Modifier).page().navigationBarsPadding()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (access.isFlightMode) {
                Text(
                    stringResource(R.string.flight_mode), Modifier.padding(horizontal = SidePadding, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    warningColor, style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = SidePadding, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                val shown = remember(number) { app.numbers.prettySoFar(number) }
                val scroll = rememberScrollState()
                // The end is where it is typed
                LaunchedEffect(shown, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
                Text(
                    shown, Modifier.weight(1f).horizontalScroll(scroll).semantics { contentDescription = number.toList().joinToString(" ") },
                    MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false, style = MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, lineHeight = 34.sp),
                )
                IconAction(
                    R.drawable.ic_keypad, stringResource(if (areKeysShown) R.string.hide_keys else R.string.show_keys), { areKeysShown = !areKeysShown },
                )
                if (number.isNotEmpty()) {
                    Box(
                        Modifier
                            .combinedClickable(
                                role = Role.Button, onClickLabel = stringResource(R.string.delete_digit),
                                onLongClick = { number = "" },
                            ) { number = number.dropLast(1) }
                            .heightIn(min = 48.dp).padding(horizontal = 13.dp),
                        Alignment.Center,
                    ) { Icon(painterResource(R.drawable.ic_backspace), stringResource(R.string.delete_digit), Modifier.size(22.dp)) }
                }
            }
            if (areKeysShown) Box(if (isLow) Modifier.weight(1f).verticalScroll(rememberScrollState()) else Modifier) {
                PadKeys(app.settings.keySounds, onHold = { key ->
                    when {
                        key == '0' -> type('+')
                        // Only on the empty pad: in the middle of a number nobody means that
                        number.isNotEmpty() -> type(key)
                        key == '1' -> caller.voicemail()
                        key in '2'..'9' -> app.settings.speed(key - '0')?.let { caller.call(it) } ?: messages.show(noSpeed.format(key - '0'))
                        else -> type(key)
                    }
                }) { type(it) }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = SidePadding, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
                if (sims.size > 1) {
                    for (sim in sims) {
                        LineButton(stringResource(R.string.call_with, sim.name), { call(sim.handle) }, Modifier.weight(1f).heightIn(min = 56.dp), strong = true)
                    }
                } else {
                    LineButton(stringResource(R.string.call), { call() }, Modifier.weight(1f).heightIn(min = 56.dp), strong = true)
                }
            }
        }
    }
}

// People first: the beginning of the name, then other words of it, then numbers
fun find(app: PhoneApp, typed: String, people: List<Person>, entries: List<Entry>): List<Match> {
    if (typed.isEmpty()) return emptyList()
    val rated = people.mapNotNull { person ->
        val rate = maxOf(matches(person.keys, typed) * 2, if (app.numbers.contains(person.number, typed)) 1 else 0)
        if (rate == 0) null else rate to person
    }.sortedByDescending { it.first }.take(MOST).map { (_, person) -> Match(person.name, noteOf(app, person), person.number) }
    val known = people.map { app.numbers.key(it.number) }.toHashSet()
    val others = entries.asSequence()
        .filter { it.number.isNotEmpty() && app.numbers.contains(it.number, typed) }
        .distinctBy { app.numbers.key(it.number) }
        .filter { app.numbers.key(it.number) !in known }
        .take(MOST - rated.size)
        .map { Match(app.numbers.pretty(it.number), "", it.number, it.sim) }
    // The same person can be in the contacts twice
    return (rated + others).distinctBy { it.name to it.number }
}

fun noteOf(app: PhoneApp, person: Person) = listOf(person.kind, together(app.numbers.pretty(person.number))).filter { it.isNotEmpty() }.joinToString(" · ")

private val rows = listOf("123", "456", "789", "*0#")

// onHold: null during a call, where holding means nothing
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PadKeys(hasSound: Boolean, onHold: ((Char) -> Unit)? = null, onKey: (Char) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val tones = remember(hasSound) { if (hasSound) KeyTones() else null }
    DisposableEffect(tones) { onDispose { tones?.close() } }
    val star = stringResource(R.string.star)
    val pound = stringResource(R.string.pound)
    val voicemail = stringResource(R.string.voicemail)
    Column(Modifier.fillMaxWidth()) {
        for (row in rows) {
            // All keys of a row are as high as the highest one
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                for (key in row) {
                    val below = keyLetters[key] ?: if (key == '0' && onHold != null) "+" else ""
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .border(0.5.dp, colors.outlineVariant)
                            .combinedClickable(
                                role = Role.Button,
                                onLongClick = onHold?.let { hold -> { hold(key) } },
                            ) {
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                tones?.play(key)
                                onKey(key)
                            }
                            .heightIn(min = 58.dp)
                            .padding(vertical = 6.dp),
                        Arrangement.Center,
                        Alignment.CenterHorizontally,
                    ) {
                        Text(
                            "$key",
                            Modifier.semantics {
                                contentDescription = when (key) {
                                    '*' -> star
                                    '#' -> pound
                                    '1' -> if (onHold != null) "1, $voicemail" else "1"
                                    else -> "$key"
                                }
                            },
                            colors.onSurface, style = MaterialTheme.typography.headlineSmall,
                        )
                        if (below.isNotEmpty()) Text(below, Modifier.clearAndSetSemantics {}, colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

// Android can have no free one, and then the keys are silent
private class KeyTones {
    private val generator = try {
        ToneGenerator(AudioManager.STREAM_DTMF, 60)
    } catch (e: RuntimeException) {
        Log.w("Phone", "No sounds for the keys", e)
        null
    }

    fun play(key: Char) {
        val tone = when (key) {
            '*' -> ToneGenerator.TONE_DTMF_S
            '#' -> ToneGenerator.TONE_DTMF_P
            else -> ToneGenerator.TONE_DTMF_0 + (key - '0')
        }
        generator?.startTone(tone, 120)
    }

    fun close() {
        generator?.release()
    }
}

fun android.content.Context.addContact(number: String) =
    open(Intent(Intent.ACTION_INSERT_OR_EDIT).setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE).putExtra(ContactsContract.Intents.Insert.PHONE, number))
