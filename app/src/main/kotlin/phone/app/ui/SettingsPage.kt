// What is set once and then left alone
package phone.app.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings as SystemSettings
import android.telecom.TelecomManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import phone.app.PhoneApp
import phone.app.R
import phone.app.data.digits
import phone.app.data.places

const val REPOSITORY = "https://github.com/t0ma5/Phone"

@Composable
fun SettingsPage(app: PhoneApp, access: Access, messages: Messages, openPage: (Place) -> Unit, back: () -> Unit) {
    val settings = app.settings
    val cantOpen = stringResource(R.string.cant_open)
    val needsContacts = stringResource(R.string.needs_contacts)
    val needsRole = stringResource(R.string.needs_role)
    val busy = stringResource(R.string.file_busy)
    // Android asks where, so the app needs no access to files
    val save = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri -> uri?.let { app.historyFile.save(it) } }
    val load = rememberLauncherForActivityResult(OpenDocument()) { uri -> uri?.let { app.historyFile.load(it) } }

    fun open(intent: Intent) {
        if (!app.open(intent)) messages.show(cantOpen)
    }

    // Without a browser the address can still be typed in elsewhere
    val noBrowser = stringResource(R.string.no_browser, REPOSITORY.removePrefix("https://"))
    fun browse(address: String) {
        if (!app.open(Intent(Intent.ACTION_VIEW, Uri.parse(address)))) messages.show(noBrowser)
    }

    fun file(launch: () -> Unit) {
        when {
            app.historyFile.isBusy -> messages.show(busy)
            !access.canRead -> if (access.needPhoneApp()) access.askToRead()
            // A phone without an app for files
            else -> try {
                launch()
            } catch (_: ActivityNotFoundException) {
                messages.show(cantOpen)
            }
        }
    }

    // Android only asks the phone app who may ring
    fun silence(on: Boolean, change: (Boolean) -> Unit) {
        if (on && !access.isPhoneApp) {
            messages.show(needsRole)
            access.needPhoneApp()
        } else {
            change(on)
        }
    }

    ToolScreen(stringResource(R.string.settings), back) {
        Column(Modifier.page().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 32.dp)) {
            Group(R.string.calls)
            Press(stringResource(R.string.notifications), stringResource(R.string.notifications_note)) {
                open(Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SystemSettings.EXTRA_APP_PACKAGE, app.packageName))
            }
            Setting(R.string.fills_screen, R.string.fills_screen_note, settings.fillsScreen) { settings.fillsScreen = it }
            Setting(R.string.begins_with_speaker, R.string.begins_with_speaker_note, settings.beginsWithSpeaker) { settings.beginsWithSpeaker = it }
            Setting(R.string.vibrates, R.string.vibrates_note, settings.vibratesWhenAnswered) { settings.vibratesWhenAnswered = it }
            Setting(R.string.asks_first, R.string.asks_first_note, settings.asksFirst) { settings.asksFirst = it }
            Press(stringResource(R.string.replies), stringResource(R.string.replies_note)) { openPage(Place.Replies) }
            if (app.sims.areSeveral) {
                Press(stringResource(R.string.sim_cards), stringResource(R.string.sim_cards_note)) { open(Intent(TelecomManager.ACTION_CHANGE_PHONE_ACCOUNTS)) }
            }

            Group(R.string.who_rings)
            Press(stringResource(R.string.blocked_numbers), stringResource(R.string.blocked_note)) {
                if (access.needPhoneApp()) {
                    val intent = app.getSystemService(TelecomManager::class.java)?.createManageBlockedNumbersIntent()
                    if (intent == null) messages.show(cantOpen) else open(intent)
                }
            }
            Setting(R.string.silence_hidden, R.string.silence_hidden_note, settings.silencesHidden) { on -> silence(on) { settings.silencesHidden = it } }
            Setting(R.string.silence_unknown, R.string.silence_unknown_note, settings.silencesUnknown) { on ->
                silence(on) {
                    settings.silencesUnknown = it
                    if (it && !access.canReadContacts) {
                        messages.show(needsContacts)
                        access.askContacts()
                    }
                }
            }
            Press(stringResource(R.string.series), stringResource(R.string.series_note)) { openPage(Place.Series()) }

            Group(R.string.dial_pad)
            Press(stringResource(R.string.speed_dial), stringResource(R.string.speed_note)) { openPage(Place.Speed) }
            Setting(R.string.key_sounds, null, settings.keySounds) { settings.keySounds = it }

            Group(R.string.look)
            Setting(R.string.light_theme, null, settings.light) { settings.light = it }

            Group(R.string.files)
            Press(stringResource(R.string.export_calls), stringResource(R.string.export_note)) { file { save.launch("Calls ${LocalDate.now()}.json") } }
            Press(stringResource(R.string.import_calls), stringResource(R.string.import_note)) {
                // Other apps give these files all kinds of types
                file { load.launch(arrayOf("*/*")) }
            }

            Group(R.string.about)
            // The browser opens it: this app can't go online, so it can't look by itself either
            val version = remember { app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty() }
            Press(stringResource(R.string.updates), stringResource(R.string.updates_note, version)) { browse("$REPOSITORY/releases/latest") }
            Press(stringResource(R.string.licences), stringResource(R.string.licences_note)) { openPage(Place.Licences) }
            Press(stringResource(R.string.github), REPOSITORY.removePrefix("https://"), R.drawable.ic_github) { browse(REPOSITORY) }
        }
    }
}

// Which key calls whom
@Composable
fun SpeedPage(app: PhoneApp, access: Access, back: () -> Unit) {
    // 0: none is being chosen
    var key by rememberSaveable { mutableIntStateOf(0) }
    if (key != 0) {
        ChoosePage(app, access, stringResource(R.string.speed_key, key), { key = 0 }) {
            app.settings.setSpeed(key, it)
            key = 0
        }
        return
    }
    ToolScreen(stringResource(R.string.speed_dial), back) {
        Column(Modifier.page().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 32.dp)) {
            val numbers = (2..9).associateWith { app.settings.speed(it) }
            LaunchedEffect(numbers) { app.contacts.load(numbers.values.filterNotNull()) }
            for ((one, number) in numbers) {
                val name = when {
                    number == null -> stringResource(R.string.speed_empty)
                    app.contacts.known(number) != null -> "${app.contacts.name(number)} · ${app.numbers.pretty(number)}"
                    else -> app.numbers.pretty(number)
                }
                Press(stringResource(R.string.speed_key, one), name) { key = one }
            }
        }
    }
}

// A contact, or a number that is typed in. null: nobody.
@Composable
private fun ChoosePage(app: PhoneApp, access: Access, title: String, back: () -> Unit, onChoose: (String?) -> Unit) = ToolScreen(title, back) {
    var words by rememberSaveable { mutableStateOf("") }
    val asked = words.trim()
    val people = app.contacts.people
    val found = remember(asked, people) {
        people.orEmpty().filter { asked.isEmpty() || places(it.name, asked).isNotEmpty() || app.numbers.contains(it.number, asked) }
    }
    val typed = if (asked.none { it.isLetter() } && asked.any { it.isDigit() }) digits(asked) else ""
    Column(Modifier.page().imePadding()) {
        LineField(words, { words = it }, stringResource(R.string.name_or_number), Modifier.padding(horizontal = SidePadding, vertical = 12.dp))
        if (typed.isNotEmpty()) Press(app.numbers.pretty(typed), stringResource(R.string.number)) { onChoose(typed) }
        if (asked.isEmpty()) BoxRow(stringResource(R.string.speed_empty), null, Modifier.padding(horizontal = SidePadding)) { onChoose(null) }
        if (!access.canReadContacts) Notice(stringResource(R.string.contacts_text), Action(stringResource(R.string.allow_contacts)) { access.askContacts() })
        LazyColumn(Modifier.navigationBarsPadding()) {
            items(found, { "${it.contact} ${it.number}" }) { person -> Press(person.name, noteOf(app, person)) { onChoose(person.number) } }
        }
    }
}

// The messages for declining. Also used on the page of a call.
@Composable
fun repliesOf(app: PhoneApp): List<String> = app.settings.replies.lines().filter { it.isNotBlank() }.ifEmpty { stringArrayResource(R.array.replies).toList() }

private const val REPLIES = 4

// Saved with each letter: the app can be closed at any time
@Composable
fun RepliesPage(app: PhoneApp, back: () -> Unit) {
    val now = repliesOf(app)
    val original = stringArrayResource(R.array.replies).toList()
    var texts by rememberSaveable { mutableStateOf(List(REPLIES) { now.getOrElse(it) { "" } }) }
    fun change(at: Int, text: String) {
        texts = texts.toMutableList().also { it[at] = text.take(160).replace('\n', ' ') }
        val next = texts.map { it.trim() }.filter { it.isNotEmpty() }
        app.settings.replies = if (next == original) "" else next.joinToString("\n")
    }
    ToolScreen(stringResource(R.string.replies), back) {
        Column(
            Modifier.page().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(horizontal = SidePadding).padding(top = 12.dp, bottom = 32.dp),
            Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.replies_text), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            for (at in 0 until REPLIES) {
                LineField(
                    texts[at], { change(at, it) }, stringResource(R.string.reply_label, at + 1),
                    keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                )
            }
        }
    }
}

@Composable
fun LicencesPage(back: () -> Unit) = ToolScreen(stringResource(R.string.licences), back) {
    Text(
        stringResource(R.string.licences_text),
        Modifier.page().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = SidePadding, vertical = 12.dp),
        MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium,
    )
}
