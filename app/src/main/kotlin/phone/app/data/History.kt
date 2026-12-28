// The list of calls. It is Android's own, there is no second one.
package phone.app.data

import android.Manifest.permission.READ_CALL_LOG
import android.Manifest.permission.WRITE_CALL_LOG
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.database.ContentObserver
import android.database.Cursor
import android.os.Handler
import android.os.Looper
import android.provider.CallLog.Calls
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.contentValuesOf
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Kind(val type: Int) {
    INCOMING(Calls.INCOMING_TYPE),
    OUTGOING(Calls.OUTGOING_TYPE),
    MISSED(Calls.MISSED_TYPE),
    DECLINED(Calls.REJECTED_TYPE),
    BLOCKED(Calls.BLOCKED_TYPE),

    // On another phone or a watch with the same number
    ELSEWHERE(Calls.ANSWERED_EXTERNALLY_TYPE),
    VOICEMAIL(Calls.VOICEMAIL_TYPE),
}

enum class Filter(val kinds: List<Kind>) {
    ALL(emptyList()),
    MISSED(listOf(Kind.MISSED)),
    INCOMING(listOf(Kind.INCOMING, Kind.ELSEWHERE)),
    OUTGOING(listOf(Kind.OUTGOING)),
    BLOCKED(listOf(Kind.BLOCKED, Kind.DECLINED)),
}

// number: empty if it was hidden. sim: how Android calls the SIM card.
data class Entry(val id: Long, val number: String, val kind: Kind, val date: Long, val seconds: Long, val sim: String)

// Calls with one number, one after the other on the same day
class Group(val entries: List<Entry>) {
    val first get() = entries.first()
    val ids get() = entries.map { it.id }
}

fun group(entries: List<Entry>, key: (String) -> String, zone: ZoneId = ZoneId.systemDefault()): List<Group> {
    fun day(entry: Entry) = Instant.ofEpochMilli(entry.date).atZone(zone).toLocalDate()
    val groups = ArrayList<ArrayList<Entry>>()
    for (entry in entries) {
        val last = groups.lastOrNull()?.first()
        if (last != null && key(last.number) == key(entry.number) && day(last) == day(entry)) groups.last() += entry else groups += arrayListOf(entry)
    }
    return groups.map(::Group)
}

private const val PAGE = 100
private val COLUMNS = arrayOf(Calls._ID, Calls.NUMBER, Calls.NUMBER_PRESENTATION, Calls.TYPE, Calls.DATE, Calls.DURATION, Calls.PHONE_ACCOUNT_ID)

class History(private val context: Context, private val scope: CoroutineScope, private val numbers: Numbers) {
    private val resolver = context.contentResolver
    private var isWatching = false
    private var again: Job? = null
    private var reading: Job? = null
    private var limit = PAGE

    // null: not read yet
    var entries by mutableStateOf<List<Entry>?>(null)
        private set
    var filter by mutableStateOf(Filter.ALL)
        private set
    var hasMore by mutableStateOf(false)
        private set

    // Deleted, but "Undo" can still bring them back
    var hidden by mutableStateOf<Set<Long>>(emptySet())
        private set

    // Goes up when something changed, for pages that read their own calls
    var version by mutableIntStateOf(0)
        private set

    val canRead get() = context.checkSelfPermission(READ_CALL_LOG) == PERMISSION_GRANTED
    val canWrite get() = context.checkSelfPermission(WRITE_CALL_LOG) == PERMISSION_GRANTED

    // The next four on the main thread

    fun refresh() {
        if (!canRead) return
        watch()
        reading?.cancel()
        reading = scope.launch {
            val wanted = filter
            val most = limit
            val read = withContext(Dispatchers.IO) { read(where(wanted), most) } ?: return@launch
            entries = read
            // Android may know kinds of calls that are left out here, so not "== most"
            hasMore = read.size >= most - most / 10 && read.isNotEmpty()
            version++
        }
    }

    fun show(next: Filter) {
        if (next == filter) return
        filter = next
        limit = PAGE
        entries = null
        refresh()
    }

    fun more() {
        if (!hasMore || reading?.isActive == true) return
        limit += maxOf(PAGE, limit / 2)
        refresh()
    }

    private fun watch() {
        if (isWatching) return
        isWatching = true
        try {
            resolver.registerContentObserver(
                Calls.CONTENT_URI, true,
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        again?.cancel()
                        again = scope.launch {
                            delay(200)
                            refresh()
                        }
                    }
                },
            )
        } catch (e: SecurityException) {
            Log.w("Phone", "No history to watch", e)
        }
    }

    fun hide(ids: Collection<Long>) {
        hidden = hidden + ids
    }

    fun unhide(ids: Collection<Long>) {
        hidden = hidden - ids.toSet()
    }

    // For good. They stay hidden until they are really gone. false: Android didn't delete them, so they are back.
    fun delete(ids: Collection<Long>, done: (Boolean) -> Unit = {}) {
        scope.launch {
            val isGone = withContext(Dispatchers.IO) { deleteNow(ids) }
            if (isGone) entries = entries?.filterNot { it.id in ids }
            unhide(ids)
            version++
            done(isGone)
        }
    }

    // All of these wait for Android: not on the main thread

    private fun deleteNow(ids: Collection<Long>): Boolean = try {
        for (some in ids.chunked(500)) resolver.delete(Calls.CONTENT_URI, "${Calls._ID} IN (${some.joinToString()})", null)
        true
    } catch (e: RuntimeException) {
        Log.e("Phone", "Could not delete calls", e)
        false
    }

    private fun where(filter: Filter) = if (filter.kinds.isEmpty()) null else "${Calls.TYPE} IN (${filter.kinds.joinToString { "${it.type}" }})"

    // null: no access, or Android gave no answer. most: null = all.
    fun read(where: String? = null, most: Int? = null, args: Array<String>? = null): List<Entry>? {
        if (!canRead) return null
        val uri = if (most == null) Calls.CONTENT_URI else Calls.CONTENT_URI.buildUpon().appendQueryParameter(Calls.LIMIT_PARAM_KEY, "$most").build()
        return try {
            resolver.query(uri, COLUMNS, where, args, "${Calls.DATE} DESC")?.use { row ->
                buildList { while (row.moveToNext()) entry(row)?.let { add(it) } }
            }
        } catch (e: RuntimeException) {
            Log.e("Phone", "Could not read the history", e)
            null
        }
    }

    private fun entry(row: Cursor): Entry? {
        val kind = Kind.entries.firstOrNull { it.type == row.getInt(3) } ?: return null
        val isShown = row.getInt(2) == Calls.PRESENTATION_ALLOWED
        // Older versions of Android write "-1" and the like for hidden numbers
        val number = row.text(1).takeIf { isShown && !it.startsWith("-") }.orEmpty()
        return Entry(row.getLong(0), number, kind, row.getLong(4), row.getLong(5), row.text(6))
    }

    // All calls with any of these numbers, the newest first. An empty one: the hidden callers.
    fun callsWith(wanted: List<String>): List<Entry>? {
        val keys = wanted.map(numbers::key).toSet()
        // The end is the same with and without the country code. What else ends like that is left out below.
        val ends = wanted.map { digits(it).takeLast(6) }
        val where = if (wanted.any { it.isEmpty() }) "${Calls.NUMBER_PRESENTATION} != ${Calls.PRESENTATION_ALLOWED} OR ${Calls.NUMBER} IS NULL OR ${Calls.NUMBER} = '' OR ${Calls.NUMBER} LIKE '-%'"
        // Spaces and dashes can be in between
        else ends.joinToString(" OR ") { "${bare(Calls.NUMBER)} LIKE ?" }
        val args = if (wanted.any { it.isEmpty() }) null else ends.map { "%$it" }.toTypedArray()
        return read(where, args = args)?.filter { numbers.key(it.number) in keys }
    }

    private fun bare(column: String) = listOf(" ", "-", "(", ")", "/", ".").fold(column) { inner, sign -> "REPLACE($inner, '$sign', '')" }

    // Not seen yet, the newest first
    fun missed(): List<Entry> = read("${Calls.TYPE} = ${Calls.MISSED_TYPE} AND ${Calls.NEW} = 1").orEmpty()

    // The notification goes too, because Telecom then says that there are 0. The role of the phone app stands for the permission.
    @SuppressLint("MissingPermission")
    fun markSeen() {
        if (canWrite) {
            try {
                resolver.update(Calls.CONTENT_URI, contentValuesOf(Calls.NEW to 0, Calls.IS_READ to 1), "${Calls.TYPE} = ${Calls.MISSED_TYPE} AND (${Calls.NEW} = 1 OR ${Calls.IS_READ} = 0)", null)
            } catch (e: RuntimeException) {
                Log.e("Phone", "Could not mark missed calls as seen", e)
            }
        }
        try {
            context.getSystemService(TelecomManager::class.java)?.cancelMissedCallsNotification()
        } catch (e: RuntimeException) {
            // Not the phone app
            Log.w("Phone", "Missed calls", e)
        }
    }

    // When an emergency number was called for the last time, 0 if not since then. Many phones keep these calls out of the history,
    // so Settings.lastEmergency counts too.
    fun lastEmergency(since: Long): Long {
        val phone = context.getSystemService(TelephonyManager::class.java) ?: return 0
        val calls = read("${Calls.TYPE} = ${Calls.OUTGOING_TYPE} AND ${Calls.DATE} > $since").orEmpty()
        return calls.firstOrNull { it.number.isNotEmpty() && isEmergency(phone, it.number) }?.date ?: 0
    }

    private fun isEmergency(phone: TelephonyManager, number: String) = try {
        phone.isEmergencyNumber(number)
    } catch (_: RuntimeException) {
        false
    }

    // The import. Says how many were added.
    fun add(calls: List<ContentValues>): Int = calls.chunked(200).sumOf { resolver.bulkInsert(Calls.CONTENT_URI, it.toTypedArray()) }
}
