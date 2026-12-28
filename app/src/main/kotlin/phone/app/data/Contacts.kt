package phone.app.data

import android.Manifest.permission.READ_CONTACTS
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.database.ContentObserver
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.PhoneLookup
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun <T> ContentResolver.rows(uri: Uri, columns: Array<String>?, where: String? = null, args: Array<String>? = null, order: String? = null, read: (Cursor) -> T): List<T> =
    query(uri, columns, where, args, order)?.use { cursor ->
        buildList { while (cursor.moveToNext()) add(read(cursor)) }
    }.orEmpty()

fun Cursor.text(column: Int): String = getString(column).orEmpty()

// Who has a number. An empty name: nobody in the contacts.
class Known(val name: String, val kind: String = "", val contact: Long = 0, val photo: String = "")

// One number of a contact
class Person(val contact: Long, val key: String, val name: String, val number: String, val kind: String, val isStarred: Boolean, val isUsual: Boolean) {
    // For the dial pad
    val keys by lazy { keysOf(name) }
}

// The contacts of the phone. Without access to them there are only numbers.
class Contacts(private val context: Context, private val scope: CoroutineScope, private val numbers: Numbers) {
    private val resolver = context.contentResolver
    private val known = mutableStateMapOf<String, Known>()
    private var isWatching = false
    private var again: Job? = null
    private var reading: Job? = null

    // All numbers of all contacts, by name. null: not read yet.
    var people by mutableStateOf<List<Person>?>(null)
        private set

    // Contacts with more than one number: there the number matters too
    var several by mutableStateOf<Set<Long>>(emptySet())
        private set

    val canRead get() = context.checkSelfPermission(READ_CONTACTS) == PERMISSION_GRANTED

    // The number until the name is known
    fun name(number: String): String = known[number]?.name.orEmpty().ifEmpty { numbers.pretty(number) }

    fun known(number: String): Known? = known[number]?.takeIf { it.name.isNotEmpty() }

    // Looked for and not found. Not as long as that isn't sure.
    fun isStranger(number: String) = canRead && known[number]?.name?.isEmpty() == true

    // On the main thread. found: only if something is known now that wasn't before.
    fun load(wanted: Collection<String>, found: () -> Unit = {}) {
        if (!canRead) return
        watch()
        val missing = wanted.toSet().filter { it.isNotEmpty() && it !in known }
        if (missing.isNotEmpty()) scope.launch { if (look(missing)) found() }
    }

    private suspend fun look(wanted: Collection<String>): Boolean {
        var isNew = false
        // The first ones are on the screen first
        for (some in wanted.chunked(20)) {
            val answers = withContext(Dispatchers.IO) { some.associateWith { lookUp(it) } }
            for ((number, answer) in answers) if (answer != null) {
                known[number] = answer
                isNew = true
            }
        }
        return isNew
    }

    // On the main thread
    fun readPeople() {
        if (!canRead || reading?.isActive == true) return
        watch()
        reading = scope.launch {
            val read = withContext(Dispatchers.IO) { all() } ?: return@launch
            people = read
            several = read.groupBy { it.contact }.filterValues { it.size > 1 }.keys
        }
    }

    private fun watch() {
        if (isWatching) return
        isWatching = true
        try {
            resolver.registerContentObserver(
                ContactsContract.Contacts.CONTENT_URI, true,
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        again?.cancel()
                        again = scope.launch {
                            // Changes come in crowds
                            delay(300)
                            look(known.keys.toList())
                            if (people != null) {
                                reading?.join()
                                readPeople()
                            }
                        }
                    }
                },
            )
        } catch (e: SecurityException) {
            // Android says so when the storage of the contacts is missing or turned off. Then there are only numbers.
            Log.w("Phone", "No contacts to watch", e)
        }
    }

    // These wait for Android: not on the main thread

    fun nameNow(number: String): String? = lookUp(number)?.name?.ifEmpty { null }

    // null: nobody knows
    fun isContactNow(number: String): Boolean? = lookUp(number)?.name?.isNotEmpty()

    // An empty name: not in the contacts. null: Android gave no answer, for example without access or without a contacts app.
    private fun lookUp(number: String): Known? {
        if (!canRead) return null
        if (number.isBlank()) return Known("")
        return try {
            val columns = arrayOf(PhoneLookup.DISPLAY_NAME, PhoneLookup.TYPE, PhoneLookup.LABEL, PhoneLookup.CONTACT_ID, PhoneLookup.PHOTO_URI)
            resolver.query(Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)), columns, null, null, null)?.use {
                var found = Known("")
                while (found.name.isBlank() && it.moveToNext()) {
                    found = Known(it.text(0).trim(), kind(it.getInt(1), it.text(2)), it.getLong(3), it.text(4))
                }
                found
            }
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun kind(type: Int, label: String) = Phone.getTypeLabel(context.resources, type, label).toString()

    private fun all(): List<Person>? = try {
        val columns = arrayOf(Phone.CONTACT_ID, Phone.LOOKUP_KEY, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL, Phone.STARRED, Phone.IS_SUPER_PRIMARY)
        resolver.rows(Phone.CONTENT_URI, columns, order = "${Phone.SORT_KEY_PRIMARY} ASC") {
            Person(it.getLong(0), it.text(1), it.text(2).trim(), it.text(3).trim(), kind(it.getInt(4), it.text(5)), it.getInt(6) != 0, it.getInt(7) != 0)
        }
            .filter { it.number.isNotEmpty() }
            // The usual one first, so it isn't the one that is left out
            .sortedByDescending { it.isUsual }
            // The same number twice, for example from WhatsApp
            .distinctBy { it.contact to numbers.key(it.number) }
            .let { some ->
                val place = HashMap<Long, Int>()
                val collator = java.text.Collator.getInstance()
                some.groupBy { it.contact }.values.sortedWith { a, b -> collator.compare(a.first().name, b.first().name) }.forEachIndexed { i, one -> place[one.first().contact] = i }
                some.sortedBy { place[it.contact] }
            }
    } catch (_: RuntimeException) {
        null
    }

    fun photo(address: String, size: Int): Bitmap? {
        if (address.isEmpty() || !canRead) return null
        return try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, Uri.parse(address))) { decoder, info, _ ->
                // Never larger than it is shown
                val scale = maxOf(1, minOf(info.size.width, info.size.height) / size)
                decoder.setTargetSampleSize(scale)
            }
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }
}
