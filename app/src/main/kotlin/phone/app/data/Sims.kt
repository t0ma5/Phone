package phone.app.data

import android.Manifest.permission.READ_PHONE_STATE
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

// name: as it is called in Android's settings, for example after the phone company
class Sim(val handle: PhoneAccountHandle, val name: String)

class Sims(private val context: Context) {
    private val telecom get() = context.getSystemService(TelecomManager::class.java)

    // Read again whenever a page is opened: a SIM card can come and go
    var all by mutableStateOf<List<Sim>>(emptyList())
        private set

    // Nobody wants to read which one it was if there is only one
    val areSeveral get() = all.size > 1

    init {
        look()
    }

    // The permission is checked first
    @SuppressLint("MissingPermission")
    fun look() {
        if (context.checkSelfPermission(READ_PHONE_STATE) != PERMISSION_GRANTED) return
        val found = try {
            telecom?.callCapablePhoneAccounts.orEmpty().mapIndexed { i, handle ->
                Sim(handle, telecom?.getPhoneAccount(handle)?.label?.toString().orEmpty().ifBlank { "SIM ${i + 1}" })
            }
        } catch (_: RuntimeException) {
            return
        }
        if (found.map { it.handle to it.name } != all.map { it.handle to it.name }) all = found
    }

    fun find(handle: PhoneAccountHandle?): Sim? = all.firstOrNull { it.handle == handle }

    // id: as in the history
    fun find(id: String): Sim? = all.firstOrNull { it.handle.id == id }
}
