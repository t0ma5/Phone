package phone.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.util.UUID
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

// Kept on disk; the screens that read a value are drawn again when it changes
class Settings(context: Context) {
    private val store = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var light by Saved(store, "light", false)

    // The page of a call instead of a notification, also while the phone is in use
    var fillsScreen by Saved(store, "fillsScreen", false)
    var beginsWithSpeaker by Saved(store, "beginsWithSpeaker", false)
    var vibratesWhenAnswered by Saved(store, "vibratesWhenAnswered", false)
    var asksFirst by Saved(store, "asksFirst", false)
    var keySounds by Saved(store, "keySounds", true)

    // These callers don't ring, see Screening
    var silencesHidden by Saved(store, "silencesHidden", false)
    var silencesUnknown by Saved(store, "silencesUnknown", false)

    // Only this app knows it, so no other one can press its buttons
    private var secret by Saved(store, "secret", "")
    val token: String get() = secret.ifEmpty { UUID.randomUUID().toString().also { secret = it } }

    // See Reminders
    var reminders by Saved<Set<String>>(store, "reminders", emptySet())

    // "+44203 020 3"
    private var seriesLines by Saved<Set<String>>(store, "series", emptySet())
    val series: List<Series> get() = seriesLines.map { Series(it.substringBefore(' '), it.substringAfter(' ')) }

    // When an emergency number was called, for Screening
    var lastEmergency by Saved(store, "lastEmergency", 0L)

    // For "Send a message" instead of answering, one in each line. Empty: those of the app.
    var replies by Saved(store, "replies", "")

    // "2 +358401234567"
    private var speed by Saved<Set<String>>(store, "speed", emptySet())

    // Which SIM card for a number, "+358401234567 name of the account"
    private var simFor by Saved<Set<String>>(store, "simFor", emptySet())

    // Which number of a contact to call without asking, "key of the contact +358401234567"
    private var numberFor by Saved<Set<String>>(store, "numberFor", emptySet())

    // What was written down about a number, "+358401234567 Plumber"
    private var notes by Saved<Set<String>>(store, "notes", emptySet())

    fun speed(key: Int): String? = speed.read("$key")

    fun setSpeed(key: Int, number: String?) {
        speed = speed.with("$key", number)
    }

    fun addSeries(one: Series) {
        seriesLines = seriesLines.with(one.start, one.typed)
    }

    fun removeSeries(one: Series) {
        seriesLines = seriesLines.with(one.start, null)
    }

    // number: as Numbers.key makes it
    fun simFor(number: String): String? = simFor.read(number)

    fun setSimFor(number: String, sim: String?) {
        simFor = simFor.with(number, sim)
    }

    // number: as Numbers.key makes it
    fun note(number: String): String = notes.read(number).orEmpty()

    fun setNote(number: String, text: String) {
        notes = notes.with(number, text.trim().ifEmpty { null })
    }

    fun numberFor(contact: String): String? = numberFor.read(contact)

    fun setNumberFor(contact: String, number: String?) {
        numberFor = numberFor.with(contact, number)
    }

    // The space ends the name, so there can be none in it
    private fun plain(name: String) = name.replace(' ', '_')

    private fun Set<String>.read(name: String) = firstOrNull { it.substringBefore(' ') == plain(name) }?.substringAfter(' ')

    private fun Set<String>.with(name: String, value: String?): Set<String> {
        val others = filterNot { it.substringBefore(' ') == plain(name) }.toSet()
        return if (value == null) others else others + "${plain(name)} $value"
    }
}

class Saved<T : Any>(private val store: SharedPreferences, private val name: String, default: T) : ReadWriteProperty<Any?, T> {
    private var value by mutableStateOf(read(default))

    override fun getValue(thisRef: Any?, property: KProperty<*>): T = value

    override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
        if (value == this.value) return
        this.value = value
        store.edit {
            when (value) {
                is Boolean -> putBoolean(name, value)
                is String -> putString(name, value)
                is Long -> putLong(name, value)
                is Set<*> -> putStringSet(name, value.map { it.toString() }.toSet())
                else -> error("Can't save $name")
            }
        }
    }

    // A value of another type can only come from another version of the app: it counts as missing
    @Suppress("UNCHECKED_CAST")
    private fun read(default: T): T = try {
        when (default) {
            is Boolean -> store.getBoolean(name, default)
            is String -> store.getString(name, null) ?: default
            is Long -> store.getLong(name, default)
            // A copy: the set of the store must not be changed
            is Set<*> -> store.getStringSet(name, null)?.toSet() ?: default
            else -> error("Can't read $name")
        } as T
    } catch (_: ClassCastException) {
        default
    }
}
