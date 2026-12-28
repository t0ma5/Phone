// Android asks this before it rings. Blocked numbers never get here: Android rejects those itself.
package phone.app.calls

import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.TelecomManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import phone.app.PhoneApp

// Android waits 5 seconds and then rings anyway
private const val LONGEST = 3_000L
private const val AGAIN = 15 * 60_000L
private const val DAY = 24 * 60 * 60_000L

// What is known about a caller. null: it couldn't be found out.
class Caller(val isHidden: Boolean, val isContact: Boolean?, val wasCalled: Boolean?, val lastTry: Long?, val isInSeries: Boolean = false)

// When in doubt it rings: a call too many is better than one too few
fun rings(caller: Caller, silencesHidden: Boolean, silencesUnknown: Boolean, lastEmergency: Long, now: Long): Boolean = when {
    // The ambulance calls back from a number that nobody knows
    lastEmergency > 0 && now - lastEmergency < DAY -> true
    caller.isHidden -> !silencesHidden
    !silencesUnknown && !caller.isInSeries -> true
    caller.isContact != false || caller.wasCalled != false -> true
    // Spam tries twice
    caller.isInSeries -> false
    // Again within 15 minutes: it seems to be important
    else -> caller.lastTry != null && now - caller.lastTry < AGAIN
}

class Screening : CallScreeningService() {
    override fun onScreenCall(callDetails: Call.Details) {
        if (callDetails.callDirection != Call.Details.DIRECTION_INCOMING) return
        val app = application as PhoneApp
        app.scope.launch {
            var isLoud = true
            try {
                // Not withTimeout around the work itself: a question to Android can't be broken off
                val work = app.scope.async(Dispatchers.IO) { decide(app, callDetails) }
                isLoud = withTimeoutOrNull(LONGEST) { work.await() } ?: true
            } catch (e: RuntimeException) {
                Log.e("Phone", "Could not look at the caller, so it rings", e)
            }
            try {
                respondToCall(callDetails, CallResponse.Builder().setSilenceCall(!isLoud).build())
            } catch (e: RuntimeException) {
                // Too late, so it rings
                Log.w("Phone", "No answer about the caller", e)
            }
        }
    }

    // null: something went wrong
    private fun decide(app: PhoneApp, details: Call.Details): Boolean? = try {
        val settings = app.settings
        val series = settings.series
        if (!settings.silencesHidden && !settings.silencesUnknown && series.isEmpty()) true else {
            val number = if (details.handlePresentation == TelecomManager.PRESENTATION_ALLOWED) details.handle?.schemeSpecificPart.orEmpty() else ""
            val now = System.currentTimeMillis()
            val told = details.extras?.getLong(Call.EXTRA_LAST_EMERGENCY_CALLBACK_TIME_MILLIS) ?: 0
            val caller = if (number.isEmpty()) Caller(isHidden = true, isContact = null, wasCalled = null, lastTry = null) else {
                val calls = app.history.callsWith(listOf(number))
                Caller(
                    isHidden = false,
                    isContact = app.contacts.isContactNow(number),
                    wasCalled = calls?.any { it.kind == phone.app.data.Kind.OUTGOING },
                    lastTry = calls?.filter { it.kind != phone.app.data.Kind.OUTGOING }?.maxOfOrNull { it.date },
                    isInSeries = app.numbers.isIn(series, number),
                )
            }
            rings(caller, settings.silencesHidden, settings.silencesUnknown, maxOf(told, settings.lastEmergency, app.history.lastEmergency(now - DAY)), now)
        }
    } catch (e: RuntimeException) {
        Log.e("Phone", "Could not look at the caller, so it rings", e)
        null
    }
}
