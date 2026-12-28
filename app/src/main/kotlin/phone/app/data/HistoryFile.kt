// Export and import of the history, as JSON. Also reads the files of Fossify Phone.
package phone.app.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.CallLog.Calls
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.contentValuesOf
import java.io.IOException
import java.io.Reader
import java.io.Writer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val FORMAT = 1

// known: were there already. done: null = it went wrong.
class Outcome(val isImport: Boolean, val done: Int?, val known: Int = 0)

class HistoryFile(private val context: Context, private val scope: CoroutineScope, private val history: History) {
    var isBusy by mutableStateOf(false)
        private set
    var outcome by mutableStateOf<Outcome?>(null)

    fun save(to: Uri) = work(isImport = false) {
        val calls = history.read() ?: throw IOException("No access to the history")
        // "wt": a longer file that was there before would leave its end otherwise
        (context.contentResolver.openOutputStream(to, "wt") ?: throw IOException("No file")).bufferedWriter().use { writeCalls(it, calls) }
        Outcome(false, calls.size)
    }

    fun load(from: Uri) = work(isImport = true) {
        val calls = (context.contentResolver.openInputStream(from) ?: throw IOException("No file")).bufferedReader().use(::readCalls)
        val there = (history.read() ?: throw IOException("No access to the history")).map(::same).toHashSet()
        // Android refuses voicemail from other apps, and all calls beside it with it
        val new = calls.filter { it.kind != Kind.VOICEMAIL && there.add(same(it)) }
        val added = history.add(new.map(::valuesOf))
        if (added < new.size) throw IOException("Only $added of ${new.size} were added")
        Outcome(true, new.size, calls.size - new.size)
    }

    private fun work(isImport: Boolean, what: () -> Outcome) {
        if (isBusy) return
        isBusy = true
        scope.launch {
            outcome = withContext(Dispatchers.IO) {
                try {
                    what()
                } catch (e: IOException) {
                    Log.e("Phone", "File", e)
                    Outcome(isImport, null)
                } catch (e: RuntimeException) {
                    // Not JSON, or not ours
                    Log.e("Phone", "File", e)
                    Outcome(isImport, null)
                }
            }
            isBusy = false
        }
    }
}

// Fossify Phone only keeps whole seconds
private fun same(call: Entry) = Triple(digits(call.number), call.date / 1000, call.kind)

private fun valuesOf(call: Entry): ContentValues = contentValuesOf(
    Calls.NUMBER to call.number,
    Calls.NUMBER_PRESENTATION to if (call.number.isEmpty()) Calls.PRESENTATION_RESTRICTED else Calls.PRESENTATION_ALLOWED,
    Calls.TYPE to call.kind.type,
    Calls.DATE to call.date,
    Calls.DURATION to call.seconds,
    // Old calls are no news
    Calls.NEW to 0,
    Calls.IS_READ to 1,
).apply { if (call.sim.isNotEmpty()) put(Calls.PHONE_ACCOUNT_ID, call.sim) }

fun writeCalls(to: Writer, calls: List<Entry>) = JsonWriter(to).use { json ->
    json.setIndent(" ")
    json.beginObject()
    json.name("app").value("Phone")
    json.name("format").value(FORMAT.toLong())
    json.name("calls").beginArray()
    for (call in calls) {
        json.beginObject()
        json.name("number").value(call.number)
        json.name("kind").value(call.kind.name.lowercase())
        json.name("date").value(call.date)
        json.name("seconds").value(call.seconds)
        if (call.sim.isNotEmpty()) json.name("sim").value(call.sim)
        json.endObject()
    }
    json.endArray()
    json.endObject()
    Unit
}

// Throws if it is something else
fun readCalls(from: Reader): List<Entry> {
    val json = JsonReader(from)
    // Fossify Phone writes only the list
    if (json.peek() == JsonToken.BEGIN_ARRAY) return buildList { readList(json) { addAll(fossify(json)) } }
    var calls: List<Entry>? = null
    json.beginObject()
    while (json.hasNext()) {
        if (json.nextName() == "calls") calls = buildList { readList(json) { own(json)?.let { add(it) } } } else json.skipValue()
    }
    json.endObject()
    return calls ?: throw IllegalStateException("No calls in the file")
}

private fun readList(json: JsonReader, one: () -> Unit) {
    json.beginArray()
    while (json.hasNext()) one()
    json.endArray()
}

private fun JsonReader.textOrEmpty(): String = if (peek() == JsonToken.NULL) {
    nextNull()
    ""
} else {
    nextString()
}

private fun own(json: JsonReader): Entry? {
    var number = ""
    var kind: Kind? = null
    var date = 0L
    var seconds = 0L
    var sim = ""
    json.beginObject()
    while (json.hasNext()) {
        when (json.nextName()) {
            "number" -> number = json.textOrEmpty()
            "kind" -> kind = json.textOrEmpty().let { name -> Kind.entries.firstOrNull { it.name.lowercase() == name } }
            "date" -> date = json.nextLong()
            "seconds" -> seconds = json.nextLong()
            "sim" -> sim = json.textOrEmpty()
            else -> json.skipValue()
        }
    }
    json.endObject()
    return if (kind == null || date <= 0) null else Entry(0, number, kind, date, seconds, sim)
}

// Several calls in a row can be in one, with the others inside of it
private fun fossify(json: JsonReader): List<Entry> {
    var number = ""
    var kind: Kind? = null
    var date = 0L
    var seconds = 0L
    var isHidden = false
    val inside = ArrayList<Entry>()
    json.beginObject()
    while (json.hasNext()) {
        when (json.nextName()) {
            "phoneNumber" -> number = json.textOrEmpty()
            "type" -> kind = json.nextInt().let { type -> Kind.entries.firstOrNull { it.type == type } }
            // Whole seconds in older files
            "startTS" -> date = json.nextLong().let { if (it < 100_000_000_000) it * 1000 else it }
            "duration" -> seconds = json.nextLong()
            "isUnknownNumber" -> isHidden = json.nextBoolean()
            "groupedCalls" -> if (json.peek() == JsonToken.NULL) json.nextNull() else readList(json) { inside += fossify(json) }
            else -> json.skipValue()
        }
    }
    json.endObject()
    val first = if (kind == null || date <= 0) null else Entry(0, if (isHidden) "" else number, kind, date, seconds, "")
    // The first one can be among those inside of it too. The import sorts that out.
    return listOfNotNull(first) + inside
}
