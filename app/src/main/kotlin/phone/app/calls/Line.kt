// One call, as the pages see it. Android's own class can't be made in tests, so nothing outside of SystemLine.kt knows it.
package phone.app.calls

import android.telecom.PhoneAccountHandle

enum class Phase {
    // Two SIM cards, and Android asks which one
    CHOOSING_SIM,
    DIALING,
    RINGING,
    ACTIVE,
    HELD,
    ENDING,
    ENDED,
}

// What is known about a call right now. Never kept: Android's answer counts, not what was pressed.
data class Info(
    val id: Int,
    val phase: Phase,
    // Empty: the caller hides it
    val number: String = "",
    val isIncoming: Boolean = false,
    // When it was answered, 0 before
    val since: Long = 0,
    val sim: PhoneAccountHandle? = null,
    val sims: List<PhoneAccountHandle> = emptyList(),
    val isConference: Boolean = false,
    // The conference it is in
    val parent: Int? = null,
    val members: List<Int> = emptyList(),
    val canHold: Boolean = false,
    val canJoin: Boolean = false,
    // Out of a conference, but still on the phone
    val canSeparate: Boolean = false,
    // Out of a conference and over
    val canDrop: Boolean = false,
    val canDeclineWithText: Boolean = false,
    // Android doesn't ring: "Do not disturb", or this app asked for it
    val isSilent: Boolean = false,
    // Silent from the start, so it doesn't fill the screen either. One that was made silent by hand stays where it is.
    val isQuiet: Boolean = false,
    val isVoicemail: Boolean = false,
    // The rest of a number with a pause: "123#" waits for a yes
    val waitingTones: String? = null,
    // Why it ended, in the words of the phone company, "Busy". Only if it never began.
    val problem: String? = null,
)

interface Line {
    val info: Info

    fun answer()
    fun decline()
    fun decline(text: String)
    fun hangUp()
    fun hold()
    fun resume()
    fun join()
    fun separate()
    fun startTone(key: Char)
    fun stopTone()
    fun sendWaitingTones(yes: Boolean)
    fun choose(sim: PhoneAccountHandle)
}
