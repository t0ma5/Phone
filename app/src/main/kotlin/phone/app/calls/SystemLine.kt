// Android's call behind a Line
package phone.app.calls

import android.os.Build
import android.telecom.Call
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.PhoneAccountSuggestion
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import androidx.core.os.BundleCompat

// idOf: null for a call that was not added (yet)
class SystemLine(private val id: Int, val call: Call, private val idOf: (Call) -> Int?, private val onChange: () -> Unit) : Line {
    private var waitingTones: String? = null
    private var wasAnswered = false

    private val listener = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) = onChange()

        override fun onDetailsChanged(call: Call, details: Call.Details) = onChange()

        override fun onParentChanged(call: Call, parent: Call?) = onChange()

        override fun onChildrenChanged(call: Call, children: List<Call>) = onChange()

        override fun onConferenceableCallsChanged(call: Call, conferenceableCalls: List<Call>) = onChange()

        override fun onPostDialWait(call: Call, remainingPostDialSequence: String) {
            waitingTones = remainingPostDialSequence
            onChange()
        }
    }

    init {
        call.registerCallback(listener)
    }

    fun close() = call.unregisterCallback(listener)

    override val info: Info
        get() {
            val details = call.details
            val state = stateOf(call)
            val phase = phaseOf(state)
            val since = details.connectTimeMillis.coerceAtLeast(0)
            if (phase == Phase.ACTIVE || phase == Phase.HELD) wasAnswered = true
            val isQuiet = isTrue(details, Call.EXTRA_SILENT_RINGING_REQUESTED) || isTrue(details, Call.EXTRA_IS_SUPPRESSED_BY_DO_NOT_DISTURB)
            val isConference = details.hasProperty(Call.Details.PROPERTY_CONFERENCE)
            return Info(
                id = id,
                phase = phase,
                number = numberOf(details),
                isIncoming = details.callDirection == Call.Details.DIRECTION_INCOMING,
                since = since,
                sim = details.accountHandle,
                sims = if (phase == Phase.CHOOSING_SIM) simsOf(details) else emptyList(),
                isConference = isConference,
                parent = call.parent?.let(idOf),
                members = call.children.mapNotNull(idOf),
                canHold = details.can(Call.Details.CAPABILITY_HOLD) || phase == Phase.HELD,
                canJoin = call.conferenceableCalls.isNotEmpty() || details.can(Call.Details.CAPABILITY_MERGE_CONFERENCE),
                canSeparate = details.can(Call.Details.CAPABILITY_SEPARATE_FROM_CONFERENCE),
                canDrop = details.can(Call.Details.CAPABILITY_DISCONNECT_FROM_CONFERENCE),
                canDeclineWithText = details.can(Call.Details.CAPABILITY_RESPOND_VIA_TEXT),
                isSilent = isQuiet,
                isQuiet = isQuiet,
                isVoicemail = details.handle?.scheme == PhoneAccount.SCHEME_VOICEMAIL,
                waitingTones = waitingTones,
                problem = if (phase == Phase.ENDED && !wasAnswered) problemOf(details.disconnectCause) else null,
            )
        }

    override fun answer() = call.answer(VideoProfile.STATE_AUDIO_ONLY)

    override fun decline() = call.reject(false, null)

    override fun decline(text: String) = call.reject(true, text)

    override fun hangUp() = call.disconnect()

    override fun hold() = call.hold()

    override fun resume() = call.unhold()

    override fun join() {
        val other = call.conferenceableCalls.firstOrNull()
        if (other != null) call.conference(other) else call.mergeConference()
    }

    override fun separate() = call.splitFromConference()

    override fun startTone(key: Char) = call.playDtmfTone(key)

    override fun stopTone() = call.stopDtmfTone()

    override fun sendWaitingTones(yes: Boolean) {
        waitingTones = null
        call.postDialContinue(yes)
        onChange()
    }

    override fun choose(sim: PhoneAccountHandle) = call.phoneAccountSelected(sim, false)
}

private fun stateOf(call: Call): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) call.details.state else @Suppress("DEPRECATION") call.state

fun phaseOf(state: Int): Phase = when (state) {
    Call.STATE_RINGING, Call.STATE_SIMULATED_RINGING -> Phase.RINGING
    Call.STATE_SELECT_PHONE_ACCOUNT -> Phase.CHOOSING_SIM
    Call.STATE_ACTIVE, Call.STATE_AUDIO_PROCESSING -> Phase.ACTIVE
    Call.STATE_HOLDING -> Phase.HELD
    Call.STATE_DISCONNECTING -> Phase.ENDING
    Call.STATE_DISCONNECTED -> Phase.ENDED
    // New, connecting, dialing, taken over from another phone
    else -> Phase.DIALING
}

private fun numberOf(details: Call.Details): String {
    // Android gives a number that is not to be shown an empty one or a word
    if (details.handlePresentation != TelecomManager.PRESENTATION_ALLOWED) return ""
    val handle = details.handle ?: details.gatewayInfo?.originalAddress ?: return ""
    return handle.schemeSpecificPart.orEmpty()
}

private fun isTrue(details: Call.Details, name: String) = details.extras?.getBoolean(name) == true || details.intentExtras?.getBoolean(name) == true

private fun simsOf(details: Call.Details): List<PhoneAccountHandle> {
    for (extras in listOfNotNull(details.extras, details.intentExtras)) {
        val sims = BundleCompat.getParcelableArrayList(extras, Call.EXTRA_SUGGESTED_PHONE_ACCOUNTS, PhoneAccountSuggestion::class.java)?.map { it.phoneAccountHandle }
        if (!sims.isNullOrEmpty()) return sims
        // The older way, in case a phone only has that one
        @Suppress("DEPRECATION")
        val older = BundleCompat.getParcelableArrayList(extras, Call.AVAILABLE_PHONE_ACCOUNTS, PhoneAccountHandle::class.java)
        if (!older.isNullOrEmpty()) return older
    }
    return emptyList()
}

// Hanging up and being hung up on are no problems
private fun problemOf(cause: DisconnectCause?): String? = when (cause?.code) {
    null, DisconnectCause.LOCAL, DisconnectCause.REMOTE, DisconnectCause.CANCELED, DisconnectCause.MISSED, DisconnectCause.REJECTED,
    DisconnectCause.ANSWERED_ELSEWHERE, DisconnectCause.CALL_PULLED,
    -> null
    else -> listOf(cause?.description, cause?.label).firstOrNull { !it.isNullOrBlank() }?.toString().orEmpty()
}
