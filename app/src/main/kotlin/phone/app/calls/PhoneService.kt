// What Android talks to when this is the phone app. If it stops, the call goes on without buttons, so it does as little as possible
// and nothing in it may throw.
package phone.app.calls

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.OutcomeReceiver
import android.os.PowerManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.CallEndpointException
import android.telecom.InCallService
import android.util.Log
import androidx.annotation.RequiresApi
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import phone.app.CallActivity
import phone.app.PhoneApp

private const val TAG = "Phone"

// Never the same twice, or the button of an old notification would end another call
private val nextId = AtomicInteger(1)

class PhoneService : InCallService(), Mixer {
    private val app get() = application as PhoneApp
    private val lines = HashMap<Call, SystemLine>()
    private val ids = HashMap<Call, Int>()
    private val ear by lazy { Ear(getSystemService(PowerManager::class.java)) }

    // What Android said last about the sound, in its old way and in the one of Android 14
    private var old = Sound()
    private var endpoints: List<CallEndpoint> = emptyList()
    private var ways: List<Way> = emptyList()
    private var endpoint: Way? = null
    private var muted: Boolean? = null

    override fun onCreate() {
        super.onCreate()
        app.calls.mixer = this
        app.calls.onChange = ::update
        app.calls.showPage = ::openPage
    }

    override fun onDestroy() {
        lines.values.forEach { it.close() }
        lines.clear()
        ids.clear()
        app.calls.onChange = {}
        app.calls.clear()
        ear.cover(false)
        app.notifications.callsAreOver(this)
        super.onDestroy()
    }

    // Also called for each call that is going on already when Android starts this service again
    override fun onCallAdded(call: Call) {
        val id = nextId.getAndIncrement()
        ids[call] = id
        val line = SystemLine(id, call, { ids[it] }) { app.calls.changed() }
        lines[call] = line
        // With it the notification is there
        app.calls.add(line)
        val info = line.info
        if (!info.isIncoming && info.number.isNotEmpty()) app.scope.launch(Dispatchers.IO) { app.dialing.noteEmergency(info.number) }
        when {
            // Failed at once, for example in flight mode: the page says why
            info.phase == Phase.ENDED -> if (!info.isIncoming) openPage()
            info.parent != null -> {}
            !info.isIncoming -> openPage()
            info.isQuiet -> {}
            // If the phone is locked the notification opens the page. Both, because some phones leave one of them out.
            isLocked(this) || !app.notifications.canFillScreen || !app.notifications.canShow || wantsPage() -> openPage()
        }
    }

    override fun onCallRemoved(call: Call) {
        lines.remove(call)?.let { line ->
            app.calls.remove(line.info.id)
            line.close()
        }
        ids.remove(call)
    }

    override fun onCanAddCallChanged(canAddCall: Boolean) {
        app.calls.canAdd = canAddCall
    }

    override fun onBringToForeground(showDialpad: Boolean) = openPage()

    // Somebody pressed the volume key. Android has made it silent already.
    override fun onSilenceRinger() {
        app.calls.all.filter { it.phase == Phase.RINGING }.forEach { app.calls.silence(it.id) }
    }

    // The settings are a file, and a broken file must not end a call
    private fun wantsPage() = try {
        app.settings.fillsScreen
    } catch (e: RuntimeException) {
        Log.w(TAG, "No settings", e)
        true
    }

    private fun openPage() {
        try {
            startActivity(Intent(this, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION))
        } catch (e: RuntimeException) {
            // The notification is there
            Log.e(TAG, "Could not open the page of the call", e)
        }
    }

    private fun update() {
        app.notifications.show(this, app.calls)
        ear.cover(app.calls.sound.now?.kind == WayKind.EAR && app.calls.all.any { it.phase == Phase.ACTIVE || it.phase == Phase.DIALING || it.phase == Phase.HELD })
    }

    // Up to Android 13 there is only this one. Newer versions call it too, and what the functions below say goes first then.
    @Deprecated("Android 14 has another way")
    @Suppress("DEPRECATION")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        if (audioState == null) return
        old = soundOf(audioState.isMuted, audioState.route, audioState.supportedRouteMask)
        tell()
    }

    // Android 14 and up

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
        endpoint = wayOf(callEndpoint)
        tell()
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onAvailableCallEndpointsChanged(availableEndpoints: List<CallEndpoint>) {
        endpoints = availableEndpoints
        ways = availableEndpoints.map(::wayOf)
        tell()
    }

    // Only what Telecom says counts for "Mute". The microphone of the whole phone (AudioManager) can say something else, and
    // on some phones it does.
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onMuteStateChanged(isMuted: Boolean) {
        muted = isMuted
        tell()
    }

    private fun tell() = app.calls.heard(
        if (ways.isEmpty()) old.copy(isMuted = muted ?: old.isMuted)
        else Sound(muted ?: old.isMuted, endpoint ?: ways.firstOrNull { it.kind == old.now?.kind }, ways),
    )

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun wayOf(endpoint: CallEndpoint): Way {
        val kind = when (endpoint.endpointType) {
            CallEndpoint.TYPE_EARPIECE -> WayKind.EAR
            CallEndpoint.TYPE_SPEAKER -> WayKind.SPEAKER
            CallEndpoint.TYPE_WIRED_HEADSET -> WayKind.HEADSET
            CallEndpoint.TYPE_BLUETOOTH -> WayKind.BLUETOOTH
            else -> WayKind.OTHER
        }
        return Way(kind, endpoint.identifier.toString(), endpoint.endpointName.toString())
    }

    override val isMicrophoneOff: Boolean
        get() = try {
            getSystemService(AudioManager::class.java)?.isMicrophoneMute == true
        } catch (e: RuntimeException) {
            Log.w(TAG, "Is the microphone off?", e)
            false
        }

    override fun mute(on: Boolean) = setMuted(on)

    override fun send(to: Way) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val found = endpoints.firstOrNull { it.identifier.toString() == to.key }
            if (found != null) {
                requestCallEndpointChange(found, mainExecutor, Asked)
                return
            }
        }
        to.key.toIntOrNull()?.let {
            @Suppress("DEPRECATION")
            setAudioRoute(it)
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private object Asked : OutcomeReceiver<Void, CallEndpointException> {
        // The page shows what onCallEndpointChanged says
        override fun onResult(result: Void?) {}

        override fun onError(error: CallEndpointException) {
            Log.w(TAG, "The sound stays where it is", error)
        }
    }
}

// Or dark
fun isLocked(context: Context): Boolean = try {
    !context.getSystemService(PowerManager::class.java).isInteractive || context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
} catch (e: RuntimeException) {
    Log.w(TAG, "Is it locked?", e)
    true
}

@Suppress("DEPRECATION")
fun soundOf(isMuted: Boolean, route: Int, supported: Int): Sound {
    val ways = listOf(
        WayKind.EAR to CallAudioState.ROUTE_EARPIECE,
        WayKind.HEADSET to CallAudioState.ROUTE_WIRED_HEADSET,
        WayKind.SPEAKER to CallAudioState.ROUTE_SPEAKER,
        WayKind.BLUETOOTH to CallAudioState.ROUTE_BLUETOOTH,
    ).filter { supported and it.second != 0 }.map { Way(it.first, "${it.second}") }
    return Sound(isMuted, ways.firstOrNull { it.key == "$route" }, ways)
}

// Turns the screen off while the phone is at the ear
private class Ear(power: PowerManager) {
    private val lock = if (power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
        power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "phone:ear").apply { setReferenceCounted(false) }
    } else {
        null
    }

    // It is let go in update() and onDestroy()
    @SuppressLint("Wakelock", "WakelockTimeout")
    fun cover(on: Boolean) {
        if (lock == null || on == lock.isHeld) return
        // Off only when the phone is away from the ear, or the cheek would press something
        if (on) lock.acquire() else lock.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
    }
}
