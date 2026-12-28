// Becoming the phone app, and what else Android must allow. Taken over from Messages.
package phone.app.ui

import android.Manifest.permission.CALL_PHONE
import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.READ_CALL_LOG
import android.Manifest.permission.READ_CONTACTS
import android.Manifest.permission.READ_PHONE_STATE
import android.Manifest.permission.WRITE_CALL_LOG
import android.app.Activity
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import phone.app.PhoneApp
import phone.app.R
import phone.app.calls.ReminderReceiver

class Access(private val app: PhoneApp) {
    // Everything here can change while the app is in the background, so it is looked at again each time
    var isPhoneApp by mutableStateOf(app.isPhoneApp)
        private set
    var canRead by mutableStateOf(app.history.canRead)
        private set
    var canReadContacts by mutableStateOf(app.contacts.canRead)
        private set
    var canNotify by mutableStateOf(true)
        private set
    var canFillScreen by mutableStateOf(true)
        private set
    var isFlightMode by mutableStateOf(app.dialing.isFlightMode)
        private set
    var isRefused by mutableStateOf(false)
    internal var askRole: () -> Unit = {}
    internal var ask: (Array<String>) -> Unit = {}

    fun look() {
        isPhoneApp = app.isPhoneApp
        canRead = app.history.canRead
        canReadContacts = app.contacts.canRead
        canNotify = NotificationManagerCompat.from(app).areNotificationsEnabled()
        canFillScreen = app.notifications.canFillScreen
        isFlightMode = app.dialing.isFlightMode
        app.sims.look()
        app.history.refresh()
        app.contacts.readPeople()
        ReminderReceiver.check(app)
    }

    // true if it can go on now, otherwise Android asks
    fun needPhoneApp(): Boolean {
        if (!isPhoneApp) askRole()
        return isPhoneApp
    }

    fun askToRead() = ask(arrayOf(READ_CALL_LOG, READ_CONTACTS))

    fun askContacts() = ask(arrayOf(READ_CONTACTS))

    fun askToCall() = ask(arrayOf(CALL_PHONE, READ_PHONE_STATE))

    internal fun askRest() {
        val wanted = listOfNotNull(
            READ_CALL_LOG, WRITE_CALL_LOG, READ_CONTACTS, CALL_PHONE, READ_PHONE_STATE,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) POST_NOTIFICATIONS else null,
        )
        // With the role Android usually gives them all
        val missing = wanted.filter { app.checkSelfPermission(it) != PERMISSION_GRANTED }
        if (missing.isNotEmpty()) ask(missing.toTypedArray())
    }
}

@Composable
fun rememberAccess(app: PhoneApp): Access {
    val access = remember(app) { Access(app) }
    val permissions = rememberLauncherForActivityResult(RequestMultiplePermissions()) { answers ->
        access.look()
        // Refused before, or restricted: Android doesn't even show the question then
        if (answers.isNotEmpty() && answers.values.none { it }) access.isRefused = true
    }
    val role = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        access.look()
        if (access.isPhoneApp) access.askRest() else if (result.resultCode != Activity.RESULT_OK) access.isRefused = true
    }
    access.ask = { permissions.launch(it) }
    access.askRole = {
        val manager = app.getSystemService(RoleManager::class.java)
        if (manager != null && manager.isRoleAvailable(RoleManager.ROLE_DIALER)) {
            role.launch(manager.createRequestRoleIntent(RoleManager.ROLE_DIALER))
        } else {
            access.isRefused = true
        }
    }
    LifecycleResumeEffect(access) {
        access.look()
        onPauseOrDispose { }
    }
    if (access.isRefused) {
        Question(stringResource(R.string.refused_title), stringResource(R.string.refused_text), stringResource(R.string.app_info), { access.isRefused = false }, {
            access.isRefused = false
            app.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.packageName, null)))
        })
    }
    return access
}

// false: there is no app for it.
// From a page it opens on top of this app: in a task of its own a contacts app would show the contact it had open before.
fun Context.open(intent: Intent): Boolean = try {
    startActivity(if (this is Activity) intent else intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

// null: Android didn't answer
suspend fun <T> io(work: () -> T): T? = withContext(Dispatchers.IO) {
    try {
        work()
    } catch (_: RuntimeException) {
        null
    }
}
