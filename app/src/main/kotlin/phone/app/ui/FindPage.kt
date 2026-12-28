// Search in all contacts and all numbers of the history
package phone.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.delay
import phone.app.PhoneApp
import phone.app.R
import phone.app.data.Person
import phone.app.data.digits
import phone.app.data.places

private const val MOST = 200

@Composable
fun FindPage(app: PhoneApp, caller: Caller, open: (Place) -> Unit, back: () -> Unit) {
    var words by rememberSaveable { mutableStateOf("") }
    // null: nothing was looked for yet
    var found by remember { mutableStateOf<List<Match>?>(null) }
    val people = app.contacts.people
    val version = app.history.version
    val asked = words.trim()
    LaunchedEffect(asked, people, version) {
        if (asked.isEmpty()) {
            found = null
            return@LaunchedEffect
        }
        // Not for each letter of someone who types fast
        delay(150)
        found = io { search(app, asked, people.orEmpty()) }.orEmpty()
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().besideCutout()) {
        SearchRow(words, { words = it }, stringResource(R.string.search), stringResource(R.string.close_search), back)
        val matches = found
        if (asked.isNotEmpty() && matches != null) {
            if (matches.isEmpty()) {
                Empty(stringResource(R.string.nothing_found))
            } else {
                LazyColumn(Modifier.page(), contentPadding = WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues()) {
                    items(matches, { "${it.name}\n${it.number}" }) { match ->
                        CallRow(match.name, match.note, { caller.tap(match.name, match.number, match.before) }, { open(Place.Number(match.number)) })
                    }
                }
            }
        }
    }
}

// Waits for Android: not on the main thread
fun search(app: PhoneApp, words: String, people: List<Person>): List<Match> {
    // "040 12" is a number, "Anna 2" is not
    val isNumber = words.none { it.isLetter() } && digits(words).any { it.isDigit() }
    val persons = people.filter { places(it.name, words).isNotEmpty() || (isNumber && app.numbers.contains(it.number, words)) }
    val matches = persons.take(MOST).map { Match(it.name, noteOf(app, it), it.number) }
    // The same person can be in the contacts twice
    if (!isNumber) return matches.distinctBy { it.name to it.number }
    // In the whole history, not only in what the list has read so far
    val known = people.map { app.numbers.key(it.number) }.toHashSet()
    val others = app.history.read().orEmpty().asSequence()
        .filter { it.number.isNotEmpty() && app.numbers.contains(it.number, words) }
        .distinctBy { app.numbers.key(it.number) }
        .filter { app.numbers.key(it.number) !in known }
        .take(MOST)
        .map { Match(app.numbers.pretty(it.number), "", it.number, it.sim) }
    return (matches + others).distinctBy { it.name to it.number }
}
