// Starts calls. Android makes them, this only asks for it.
package phone.app.data

import android.Manifest.permission.CALL_PHONE
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.os.Bundle
import android.provider.Settings.Global
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.util.Log

enum class Dialed { DONE, NOT_ALLOWED, FAILED }

// "*#06#" and what phone companies have, "*100#"
private val command = Regex("""[*#][\d*#]*#""")

// "*#*#4636#*#*" opens hidden pages of the phone
private val secret = Regex("""\*#\*#(\d+)#\*#\*""")

fun secretOf(text: String): String? = secret.matchEntire(text)?.groupValues?.get(1)

fun isCommand(text: String) = command.matches(text)

class Dialing(private val context: Context, private val settings: Settings, private val numbers: Numbers, private val sims: Sims) {
    private val telecom get() = context.getSystemService(TelecomManager::class.java)

    val canCall get() = context.checkSelfPermission(CALL_PHONE) == PERMISSION_GRANTED

    val isFlightMode get() = Global.getInt(context.contentResolver, Global.AIRPLANE_MODE_ON, 0) != 0

    // sim: pressed for this call. before: the one the last call with this number had.
    // Without any of them Android takes the usual one or asks, and that question comes on the page of the call.
    fun call(number: String, sim: PhoneAccountHandle? = null, before: String = ""): Dialed {
        val wanted = digits(number).ifEmpty { number.trim() }
        if (wanted.isEmpty()) return Dialed.FAILED
        if (isCommand(wanted) && sim == null && handleCommand(wanted)) return Dialed.DONE
        sims.look()
        val chosen = sim ?: settings.simFor(numbers.key(wanted))?.let(sims::find)?.handle ?: sims.find(before)?.handle
        noteEmergency(wanted)
        return place(Uri.fromParts("tel", wanted, null), chosen)
    }

    fun voicemail(): Dialed = place(Uri.fromParts("voicemail", "", null), null)

    // The permission is checked first
    @SuppressLint("MissingPermission")
    private fun place(address: Uri, sim: PhoneAccountHandle?): Dialed {
        if (!canCall) return Dialed.NOT_ALLOWED
        val telecom = telecom ?: return Dialed.FAILED
        return try {
            telecom.placeCall(address, Bundle().apply { if (sim != null) putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, sim) })
            Dialed.DONE
        } catch (e: RuntimeException) {
            Log.e("Phone", "Could not call", e)
            Dialed.FAILED
        }
    }

    // Whoever calls back after that must get through, see Screening. Most phones keep emergency calls out of the history.
    fun noteEmergency(number: String) {
        try {
            if (context.getSystemService(TelephonyManager::class.java)?.isEmergencyNumber(number) == true) settings.lastEmergency = System.currentTimeMillis()
        } catch (e: RuntimeException) {
            Log.w("Phone", "Is it an emergency number?", e)
        }
    }

    // Only the phone app may do these. Its role stands for the permission.

    @SuppressLint("MissingPermission")
    private fun handleCommand(text: String): Boolean = try {
        telecom?.handleMmi(text) == true
    } catch (e: RuntimeException) {
        Log.w("Phone", "Not a command", e)
        false
    }

    // Also stops the vibration
    @SuppressLint("MissingPermission")
    fun silence() {
        try {
            telecom?.silenceRinger()
        } catch (e: RuntimeException) {
            Log.w("Phone", "Could not silence it", e)
        }
    }

    fun openSecret(code: String) {
        try {
            context.getSystemService(TelephonyManager::class.java)?.sendDialerSpecialCode(code)
        } catch (e: RuntimeException) {
            Log.w("Phone", "Not a hidden page", e)
        }
    }
}
