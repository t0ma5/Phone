// All calls that are going on, and where the sound goes. Needs no contacts, no settings and no history: a mistake there must
// never keep somebody from answering.
package phone.app.calls

import android.telecom.PhoneAccountHandle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

// main: the one that the big buttons are for. others: a second call, or the one on hold.
class Picked(val main: Info?, val others: List<Info>)

// What needs an answer comes first
private val order = listOf(Phase.RINGING, Phase.CHOOSING_SIM, Phase.DIALING, Phase.ACTIVE, Phase.HELD, Phase.ENDING)

fun pick(all: List<Info>): Picked {
    val ids = all.map { it.id }.toSet()
    // Those in a conference are on the page of the conference. If that one is gone already, they count for themselves.
    val single = all.filter { it.phase != Phase.ENDED && (it.parent == null || it.parent !in ids) }.sortedBy { order.indexOf(it.phase) }
    return Picked(single.firstOrNull(), single.drop(1))
}

enum class WayKind { EAR, SPEAKER, HEADSET, BLUETOOTH, OTHER }

// Where the sound can go. key: how Android calls it.
data class Way(val kind: WayKind, val key: String, val name: String = "")

data class Sound(val isMuted: Boolean = false, val now: Way? = null, val ways: List<Way> = emptyList())

private val awayFromSpeaker = listOf(WayKind.HEADSET, WayKind.BLUETOOTH, WayKind.EAR)

// What Android can do with the sound. There only while there is a call.
interface Mixer {
    fun mute(on: Boolean)
    fun send(to: Way)
}

// Shown for a moment after the call
class Ended(val info: Info)

class Calls {
    private val lines = LinkedHashMap<Int, Line>()

    var all by mutableStateOf<List<Info>>(emptyList())
        private set
    var sound by mutableStateOf(Sound())
        private set
    var ended by mutableStateOf<Ended?>(null)

    var mixer: Mixer? = null

    // The service: notification, screen at the ear
    var onChange: () -> Unit = {}

    // A setting. Asked only at the moment it matters.
    var beginsWithSpeaker: () -> Boolean = { false }

    // Made silent here. Android has no place to ask for it.
    private val silenced = HashSet<Int>()

    // The first call that was answered asks for the speaker. Android may tell a moment later where the sound can go.
    private var hasBegun = false
    private var wantsSpeaker = false

    val picked get() = pick(all)
    val isOnPhone get() = picked.main != null

    fun find(id: Int): Info? = all.firstOrNull { it.id == id }

    fun add(line: Line) {
        lines[line.info.id] = line
        ended = null
        changed()
    }

    fun remove(id: Int) {
        val last = lines.remove(id)?.info
        silenced -= id
        if (last != null && lines.isEmpty()) ended = Ended(last)
        changed()
        if (lines.isEmpty()) {
            hasBegun = false
            wantsSpeaker = false
            sound = Sound()
        }
    }

    // Whether Android takes one more call
    var canAdd by mutableStateOf(true)

    // Something is different: everything is read again
    fun changed() {
        all = lines.values.map { it.info }.map { if (it.id in silenced) it.copy(isSilent = true) else it }
        if (!hasBegun && all.any { it.phase == Phase.ACTIVE }) {
            hasBegun = true
            wantsSpeaker = beginsWithSpeaker()
        }
        beginWithSpeaker()
        onChange()
    }

    fun heard(next: Sound) {
        sound = next
        beginWithSpeaker()
        onChange()
    }

    private fun beginWithSpeaker() {
        if (!wantsSpeaker || sound.ways.isEmpty()) return
        wantsSpeaker = false
        // Somebody with headphones or in a car doesn't want it loud
        if (sound.ways.any { it.kind == WayKind.HEADSET || it.kind == WayKind.BLUETOOTH }) return
        sound.ways.firstOrNull { it.kind == WayKind.SPEAKER }?.let { mixer?.send(it) }
    }

    fun mute(on: Boolean) = mixer?.mute(on)

    fun send(to: Way) {
        // Chosen by hand: that counts
        wantsSpeaker = false
        mixer?.send(to)
    }

    // For the notification, where there is no room for a list. Away from the speaker means to what is connected, or to the ear.
    fun turnSpeaker() {
        val next = if (sound.now?.kind == WayKind.SPEAKER) awayFromSpeaker.firstNotNullOfOrNull { kind -> sound.ways.firstOrNull { it.kind == kind } }
        else sound.ways.firstOrNull { it.kind == WayKind.SPEAKER }
        next?.let(::send)
    }

    fun answer(id: Int) = act(id) { if (it.info.phase == Phase.RINGING) it.answer() }

    // Declines one that rings, hangs up any other
    fun end(id: Int) = act(id) { if (it.info.phase == Phase.RINGING) it.decline() else it.hangUp() }

    fun decline(id: Int, text: String) = act(id) { if (it.info.phase == Phase.RINGING) it.decline(text) }

    fun silence(id: Int) {
        if (id !in lines) return
        silenced += id
        changed()
    }

    fun hold(id: Int) = act(id) { it.hold() }

    // Android puts the other one on hold by itself
    fun resume(id: Int) = act(id) { it.resume() }

    fun join() {
        // Only one of the two may know that they can be joined
        val able = picked.let { listOfNotNull(it.main) + it.others }.firstOrNull { it.canJoin } ?: return
        act(able.id) { it.join() }
    }

    fun separate(id: Int) = act(id) { it.separate() }
    fun startTone(id: Int, key: Char) = act(id) { it.startTone(key) }
    fun stopTone(id: Int) = act(id) { it.stopTone() }
    fun sendWaitingTones(id: Int, yes: Boolean) = act(id) { it.sendWaitingTones(yes) }
    fun choose(id: Int, sim: PhoneAccountHandle) = act(id) { it.choose(sim) }

    // It may be over by now
    private fun act(id: Int, what: (Line) -> Unit) {
        lines[id]?.let(what)
    }

    // The service is gone. Android starts it again if there are still calls, and then tells all of them once more.
    fun clear() {
        lines.clear()
        silenced.clear()
        mixer = null
        all = emptyList()
        sound = Sound()
        hasBegun = false
        wantsSpeaker = false
    }
}
