package phone.app

import android.telecom.Call
import android.telecom.CallAudioState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import phone.app.calls.Caller
import phone.app.calls.Calls
import phone.app.calls.Info
import phone.app.calls.Mixer
import phone.app.calls.Phase
import phone.app.calls.Sound
import phone.app.calls.Way
import phone.app.calls.WayKind
import phone.app.calls.phaseOf
import phone.app.calls.pick
import phone.app.calls.rings
import phone.app.calls.soundOf

private val ear = Way(WayKind.EAR, "1")
private val speaker = Way(WayKind.SPEAKER, "8")
private val headset = Way(WayKind.HEADSET, "4")
private const val NOW = 1_800_000_000_000L
private const val MINUTE = 60_000L

// What happens during calls, without a phone
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CallsTest {
    private class FakeMixer : Mixer {
        val sent = ArrayList<Way>()
        val muted = ArrayList<Boolean>()

        override var isMicrophoneOff = false

        override fun mute(on: Boolean) {
            muted += on
        }

        override fun send(to: Way) {
            sent += to
        }
    }

    @Test
    fun `a ringing call comes before the one that is going on`() {
        val picked = pick(listOf(Info(1, Phase.ACTIVE), Info(2, Phase.RINGING)))
        assertEquals(2, picked.main?.id)
        assertEquals(listOf(1), picked.others.map { it.id })
    }

    @Test
    fun `an active call comes before the one on hold, and ended ones are gone`() {
        val picked = pick(listOf(Info(1, Phase.HELD), Info(2, Phase.ACTIVE), Info(3, Phase.ENDED)))
        assertEquals(2, picked.main?.id)
        assertEquals(listOf(1), picked.others.map { it.id })
        assertNull(pick(listOf(Info(3, Phase.ENDED))).main)
    }

    @Test
    fun `calls of a conference are inside of it, until it is gone`() {
        val members = listOf(Info(1, Phase.ACTIVE, parent = 3), Info(2, Phase.ACTIVE, parent = 3))
        val whole = pick(members + Info(3, Phase.ACTIVE, isConference = true, members = listOf(1, 2)))
        assertEquals(3, whole.main?.id)
        assertTrue(whole.others.isEmpty())
        // Nobody may be left without "Hang up"
        val rest = pick(members)
        assertEquals(2, listOfNotNull(rest.main).size + rest.others.size)
    }

    @Test
    fun `answering, declining and hanging up`() {
        val calls = Calls()
        val line = FakeLine(Info(1, Phase.RINGING, ANNA, isIncoming = true), calls)
        calls.add(line)
        calls.answer(1)
        assertEquals(Phase.ACTIVE, calls.picked.main?.phase)
        // The button of an old notification must not answer twice, and "Decline" hangs up now
        calls.answer(1)
        calls.end(1)
        assertEquals(listOf("answer", "hang up"), line.asked)
        // One that is gone
        calls.remove(1)
        calls.answer(1)
        calls.end(1)
        assertFalse(calls.isOnPhone)
        assertNotNull(calls.ended)
    }

    @Test
    fun `silent stays silent, also when Android tells something new`() {
        val calls = Calls()
        calls.add(FakeLine(Info(1, Phase.RINGING), calls))
        calls.silence(1)
        calls.changed()
        assertTrue(calls.picked.main!!.isSilent)
        assertEquals(Phase.RINGING, calls.picked.main!!.phase)
    }

    @Test
    fun `mute is what Android says, not what was pressed`() {
        val calls = Calls()
        val mixer = FakeMixer()
        calls.mixer = mixer
        calls.mute(true)
        assertEquals(listOf(true), mixer.muted)
        assertFalse(calls.sound.isMuted)
        calls.heard(Sound(isMuted = true))
        assertTrue(calls.sound.isMuted)
    }

    // An incoming call that is answered at NOW. The clock of the test can go on.
    private class Beginning(val mixer: FakeMixer = FakeMixer()) {
        var now = NOW
        val waiting = ArrayList<() -> Unit>()
        val calls = Calls().also {
            it.mixer = mixer
            it.clock = { now }
            it.ticks = { now }
            it.later = { what -> waiting += what }
        }

        fun answer(since: Long = NOW) = calls.add(FakeLine(Info(1, Phase.ACTIVE, isIncoming = true, since = since), calls))
    }

    @Test
    fun `a call that begins muted is unmuted, at most twice`() {
        val test = Beginning()
        test.calls.heard(Sound(isMuted = true))
        assertTrue(test.mixer.muted.isEmpty())
        test.answer()
        assertEquals(listOf(false), test.mixer.muted)
        // Android tells the same again before it has done it
        test.calls.changed()
        test.calls.heard(Sound(isMuted = true))
        assertEquals(listOf(false), test.mixer.muted)
        test.now += 1000
        test.calls.heard(Sound(isMuted = true))
        test.now += 1000
        test.calls.heard(Sound(isMuted = true))
        assertEquals(listOf(false, false), test.mixer.muted)
    }

    @Test
    fun `also when it is muted as soon as it is dialed`() {
        val test = Beginning()
        val dialed = FakeLine(Info(1, Phase.DIALING), test.calls)
        test.calls.add(dialed)
        test.calls.heard(Sound(isMuted = true))
        test.now += 20_000
        dialed.info = dialed.info.copy(since = test.now)
        dialed.resume()
        assertEquals(listOf(false), test.mixer.muted)
    }

    @Test
    fun `also if only the microphone of the phone is off, a moment later`() {
        val test = Beginning()
        test.answer()
        assertTrue(test.mixer.muted.isEmpty())
        test.mixer.isMicrophoneOff = true
        test.now += 1000
        test.waiting.forEach { it() }
        assertEquals(listOf(false), test.mixer.muted)
    }

    @Test
    fun `nobody is unmuted who wants to be muted`() {
        // Pressed before the other side answered
        val before = Beginning()
        before.calls.mute(true)
        before.calls.heard(Sound(isMuted = true))
        before.answer()
        assertEquals(listOf(true), before.mixer.muted)
        // Pressed right after
        val after = Beginning()
        after.answer()
        after.calls.mute(true)
        after.calls.heard(Sound(isMuted = true))
        assertEquals(listOf(true), after.mixer.muted)
        // With a button of the headphones, later
        val later = Beginning()
        later.answer()
        later.now += 5000
        later.calls.heard(Sound(isMuted = true))
        assertTrue(later.mixer.muted.isEmpty())
        // On a watch, while it rings on the other side
        val watch = Beginning()
        val dialed = FakeLine(Info(1, Phase.DIALING), watch.calls)
        watch.calls.add(dialed)
        watch.now += 5000
        watch.calls.heard(Sound(isMuted = true))
        dialed.info = dialed.info.copy(since = watch.now)
        dialed.resume()
        assertTrue(watch.mixer.muted.isEmpty())
        // The app was started again while another call is on hold
        val held = Beginning()
        held.calls.heard(Sound(isMuted = true))
        held.calls.add(FakeLine(Info(2, Phase.HELD, since = NOW - MINUTE), held.calls))
        held.answer()
        assertTrue(held.mixer.muted.isEmpty())
        // The app was started again during the call
        val again = Beginning()
        again.calls.heard(Sound(isMuted = true))
        again.answer(since = NOW - MINUTE)
        assertTrue(again.mixer.muted.isEmpty())
        assertTrue(again.waiting.isEmpty())
    }

    @Test
    fun `tells when the other side answers, only for calls that were dialed`() {
        val calls = Calls()
        var answered = 0
        calls.onAnswered = { answered++ }
        val dialed = FakeLine(Info(1, Phase.DIALING), calls)
        calls.add(dialed)
        assertEquals(0, answered)
        dialed.resume()
        assertEquals(1, answered)
        calls.hold(1)
        calls.resume(1)
        assertEquals(1, answered)
        calls.add(FakeLine(Info(2, Phase.RINGING, isIncoming = true), calls))
        calls.answer(2)
        val conference = FakeLine(Info(3, Phase.DIALING, isConference = true), calls)
        calls.add(conference)
        conference.resume()
        assertEquals(1, answered)
    }

    @Test
    fun `begins with the speaker once, when it is answered`() {
        val calls = Calls()
        val mixer = FakeMixer()
        calls.mixer = mixer
        calls.beginsWithSpeaker = { true }
        calls.heard(Sound(false, ear, listOf(ear, speaker)))
        calls.add(FakeLine(Info(1, Phase.RINGING), calls))
        assertTrue(mixer.sent.isEmpty())
        calls.answer(1)
        assertEquals(listOf(speaker), mixer.sent)
        calls.hold(1)
        calls.resume(1)
        assertEquals(listOf(speaker), mixer.sent)
    }

    @Test
    fun `not with the speaker while headphones are connected`() {
        val calls = Calls()
        val mixer = FakeMixer()
        calls.mixer = mixer
        calls.beginsWithSpeaker = { true }
        calls.add(FakeLine(Info(1, Phase.ACTIVE), calls))
        // Android tells it later than the call
        calls.heard(Sound(false, headset, listOf(headset, speaker)))
        assertTrue(mixer.sent.isEmpty())
    }

    @Test
    fun `joining asks the one that can`() {
        val calls = Calls()
        val first = FakeLine(Info(1, Phase.ACTIVE), calls)
        val second = FakeLine(Info(2, Phase.HELD, canJoin = true), calls)
        calls.add(first)
        calls.add(second)
        calls.join()
        assertTrue(first.asked.isEmpty())
        assertEquals(listOf("join"), second.asked)
    }

    @Test
    fun `where the sound can go, up to Android 13`() {
        val sound = soundOf(true, CallAudioState.ROUTE_SPEAKER, CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER)
        assertTrue(sound.isMuted)
        assertEquals(WayKind.SPEAKER, sound.now?.kind)
        assertEquals(listOf(WayKind.EAR, WayKind.SPEAKER), sound.ways.map { it.kind })
    }

    @Test
    fun `what Android calls the states`() {
        assertEquals(Phase.RINGING, phaseOf(Call.STATE_RINGING))
        assertEquals(Phase.CHOOSING_SIM, phaseOf(Call.STATE_SELECT_PHONE_ACCOUNT))
        assertEquals(Phase.DIALING, phaseOf(Call.STATE_CONNECTING))
        assertEquals(Phase.ENDED, phaseOf(Call.STATE_DISCONNECTED))
    }

    private fun stranger(lastTry: Long? = null) = Caller(isHidden = false, isContact = false, wasCalled = false, lastTry = lastTry)

    @Test
    fun `everybody rings if nothing is turned on`() {
        assertTrue(rings(stranger(), silencesHidden = false, silencesUnknown = false, lastEmergency = 0, now = NOW))
        assertTrue(rings(Caller(true, null, null, null), silencesHidden = false, silencesUnknown = true, lastEmergency = 0, now = NOW))
    }

    @Test
    fun `strangers are silent, and ring when they try again`() {
        fun tries(lastTry: Long?): Boolean = rings(stranger(lastTry), silencesHidden = false, silencesUnknown = true, lastEmergency = 0, now = NOW)
        assertFalse(tries(null))
        assertFalse(tries(NOW - 16 * MINUTE))
        assertTrue(tries(NOW - 14 * MINUTE))
    }

    @Test
    fun `a series of numbers is silent, also when it tries again, but contacts ring`() {
        fun comes(isContact: Boolean?, wasCalled: Boolean? = false, emergency: Long = 0): Boolean =
            rings(Caller(false, isContact, wasCalled, NOW - MINUTE, isInSeries = true), silencesHidden = false, silencesUnknown = false, lastEmergency = emergency, now = NOW)
        assertFalse(comes(isContact = false))
        assertTrue(comes(isContact = true))
        assertTrue(comes(isContact = null))
        assertTrue(comes(isContact = false, wasCalled = true))
        assertTrue(comes(isContact = false, emergency = NOW - MINUTE))
    }

    @Test
    fun `the speaker button of the notification goes there and back`() {
        val calls = Calls()
        val mixer = FakeMixer()
        calls.mixer = mixer
        val car = Way(WayKind.BLUETOOTH, "2")
        calls.heard(Sound(false, ear, listOf(ear, speaker)))
        calls.turnSpeaker()
        calls.heard(Sound(false, speaker, listOf(ear, speaker)))
        calls.turnSpeaker()
        calls.heard(Sound(false, speaker, listOf(ear, speaker, car)))
        calls.turnSpeaker()
        assertEquals(listOf(speaker, ear, car), mixer.sent)
    }

    @Test
    fun `it rings when in doubt, for people who were called, and after an emergency call`() {
        fun comes(caller: Caller, emergency: Long = 0): Boolean = rings(caller, silencesHidden = true, silencesUnknown = true, lastEmergency = emergency, now = NOW)
        assertTrue(comes(Caller(false, isContact = null, wasCalled = false, lastTry = null)))
        assertTrue(comes(Caller(false, isContact = false, wasCalled = null, lastTry = null)))
        assertTrue(comes(Caller(false, isContact = false, wasCalled = true, lastTry = null)))
        assertTrue(comes(Caller(false, isContact = true, wasCalled = false, lastTry = null)))
        val hidden = Caller(true, null, null, null)
        assertFalse(comes(hidden))
        assertTrue(comes(hidden, NOW - 60 * MINUTE))
        assertFalse(comes(hidden, NOW - 25 * 60 * MINUTE))
    }
}
