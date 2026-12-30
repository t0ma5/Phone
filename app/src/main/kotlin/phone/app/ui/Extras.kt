// "Remind me", notes, the question before a call, and the page for series of numbers
package phone.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDateTime
import phone.app.PhoneApp
import phone.app.R
import phone.app.data.Soon
import phone.app.data.millisOf
import phone.app.data.reminderTimes

@Composable
fun ReminderBox(app: PhoneApp, number: String, onClose: () -> Unit, onChoose: (Long) -> Unit) {
    val times = remember { reminderTimes(LocalDateTime.now()) }
    // The box can have been open for a while
    fun millis(soon: Soon, time: LocalDateTime) = if (soon == Soon.HOUR) System.currentTimeMillis() + 60 * 60_000L else millisOf(time)
    ActionBox(stringResource(R.string.remind_me), nameOf(app, number), onClose, listOf(Action(stringResource(R.string.cancel), onClick = onClose))) {
        Column {
            for ((soon, time) in times) {
                val name = when (soon) {
                    Soon.HOUR -> R.string.in_1_hour
                    Soon.TODAY -> R.string.this_morning
                    Soon.EVENING -> R.string.this_evening
                    Soon.TOMORROW -> R.string.tomorrow_morning
                }
                BoxRow(stringResource(name), clock(millisOf(time))) { onChoose(millis(soon, time)) }
            }
        }
    }
}

private const val LONGEST_NOTE = 200

@Composable
fun NoteBox(app: PhoneApp, number: String, onClose: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(app.noteOf(number)) }
    Question(stringResource(R.string.note), nameOf(app, number), stringResource(R.string.save), onClose, { onSave(text.trim()) }) {
        LineField(
            text,
            // Not in the middle of an emoji
            { typed -> text = typed.take(LONGEST_NOTE).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it } },
            stringResource(R.string.note_label),
            keyboard = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), onDone = { onSave(text.trim()) },
        )
    }
}

// What the lists ask for. Above all pages, so it is only there once.
@Composable
fun CallerBoxes(app: PhoneApp, caller: Caller) {
    caller.asked?.let { asked ->
        Question(
            stringResource(R.string.call_question, asked.name), app.numbers.pretty(asked.number).takeIf { it != asked.name }, stringResource(R.string.call),
            { caller.asked = null },
            {
                caller.asked = null
                caller.call(asked.number, before = asked.before)
            },
        )
    }
    caller.reminding?.let { number ->
        ReminderBox(app, number, { caller.reminding = null }) { at ->
            caller.reminding = null
            caller.setReminder(number, at)
        }
    }
}

// Who is silent although others ring. first: a number that is in one of them, to be made shorter.
@Composable
fun SeriesPage(app: PhoneApp, access: Access, messages: Messages, first: String, back: () -> Unit) {
    var typed by rememberSaveable { mutableStateOf(first) }
    var isWrong by rememberSaveable { mutableStateOf(false) }
    val removed = stringResource(R.string.series_removed)
    val all = app.settings.series

    fun add() {
        if (typed.isBlank()) return
        val series = app.numbers.seriesOf(typed)
        isWrong = series == null
        if (series == null || !access.needPhoneApp()) return
        app.settings.addSeries(series)
        typed = ""
        if (!(access.canReadContacts && access.canRead)) access.askToRead()
    }

    ToolScreen(stringResource(R.string.series), back) {
        Column(Modifier.page().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(bottom = 32.dp)) {
            Column(Modifier.padding(horizontal = SidePadding, vertical = 12.dp), Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.series_text), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                LineField(
                    typed,
                    {
                        typed = it.take(30)
                        isWrong = false
                    },
                    stringResource(R.string.series_label), problem = if (isWrong) stringResource(R.string.series_wrong) else null,
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done), onDone = ::add,
                )
                LineButton(stringResource(R.string.series_add), ::add, strong = true)
            }
            if (all.isNotEmpty() && !(access.canReadContacts && access.canRead)) {
                Notice(stringResource(R.string.needs_contacts), Action(stringResource(R.string.turn_on)) { access.askToRead() })
            }
            for (series in all.sortedBy { it.start }) {
                Press(series.typed, stringResource(R.string.series_remove)) {
                    app.settings.removeSeries(series)
                    messages.show(removed, { app.settings.addSeries(series) })
                }
            }
        }
    }
}
