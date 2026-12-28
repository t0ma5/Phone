package phone.app

import android.Manifest.permission.CALL_PHONE
import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.READ_CALL_LOG
import android.Manifest.permission.READ_CONTACTS
import android.Manifest.permission.READ_PHONE_STATE
import android.Manifest.permission.WRITE_CALL_LOG
import android.app.role.RoleManager
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.UriMatcher
import android.database.Cursor
import android.database.MatrixCursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.CallLog.Calls
import android.provider.ContactsContract
import android.telecom.PhoneAccountHandle
import android.telephony.TelephonyManager
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLog
import phone.app.calls.Info
import phone.app.calls.Line
import phone.app.calls.Phase

const val ANNA = "+358401111111"
const val ANNA_WORK = "+358402222222"
const val JOSE = "+358403333333"
const val STRANGER = "+358504444444"

// Android's history. A real database, so what the app asks for must be right SQL.
class FakeHistory : ContentProvider() {
    companion object {
        lateinit var db: SQLiteDatabase

        fun add(number: String, type: Int, date: Long, seconds: Long = 0, isNew: Boolean = false): Long = db.insert(
            "calls", null,
            ContentValues().apply {
                put(Calls.NUMBER, number)
                put(Calls.NUMBER_PRESENTATION, if (number.isEmpty()) Calls.PRESENTATION_RESTRICTED else Calls.PRESENTATION_ALLOWED)
                put(Calls.TYPE, type)
                put(Calls.DATE, date)
                put(Calls.DURATION, seconds)
                put(Calls.NEW, if (isNew) 1 else 0)
            },
        )

        fun count(): Int = db.rawQuery("SELECT COUNT(*) FROM calls", null).use {
            it.moveToFirst()
            it.getInt(0)
        }
    }

    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor =
        db.query("calls", projection, selection, selectionArgs, null, null, sortOrder, uri.getQueryParameter(Calls.LIMIT_PARAM_KEY))

    override fun insert(uri: Uri, values: ContentValues?): Uri = ContentUris.withAppendedId(uri, db.insert("calls", null, values))

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int =
        db.update("calls", values, selection, selectionArgs)

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = db.delete("calls", selection, selectionArgs)

    override fun getType(uri: Uri): String? = null
}

// type: 1 home, 2 mobile, 3 work
class FakeContact(val id: Long, val key: String, val name: String, val number: String, val type: Int, val star: Int)

class FakeContacts : ContentProvider() {
    companion object {
        var all: List<FakeContact> = emptyList()
    }

    private val matcher = UriMatcher(UriMatcher.NO_MATCH).apply {
        addURI(ContactsContract.AUTHORITY, "phone_lookup/*", 1)
        addURI(ContactsContract.AUTHORITY, "data/phones", 2)
    }

    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor {
        val found = when (matcher.match(uri)) {
            1 -> all.filter { it.number.takeLast(9) == uri.lastPathSegment.orEmpty().takeLast(9) }
            2 -> all
            else -> emptyList()
        }
        val columns = projection.orEmpty()
        return MatrixCursor(columns).apply {
            for (one in found) {
                addRow(
                    columns.map {
                        when (it) {
                            "display_name" -> one.name
                            "contact_id" -> one.id
                            "lookup" -> one.key
                            "data1" -> one.number
                            "data2", "type" -> one.type
                            "starred" -> one.star
                            "is_super_primary" -> 0
                            else -> null
                        }
                    },
                )
            }
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0
    override fun getType(uri: Uri): String? = null
}

// A phone in Finland, with this app as its phone app
fun installPhone(isPhoneApp: Boolean = true, country: String = "fi"): PhoneApp {
    // Anna with two numbers and a star, and José
    FakeContacts.all = listOf(
        FakeContact(1, "anna", "Anna Maria", ANNA, 2, 1),
        FakeContact(1, "anna", "Anna Maria", ANNA_WORK, 3, 1),
        FakeContact(2, "jose", "José", JOSE, 2, 0),
    )
    // The log of the app belongs into the report of a failed test
    ShadowLog.stream = System.out
    FakeHistory.db = SQLiteDatabase.create(null).apply {
        execSQL(
            "CREATE TABLE calls (_id INTEGER PRIMARY KEY AUTOINCREMENT, number TEXT, presentation INTEGER DEFAULT 1, type INTEGER, date INTEGER, duration INTEGER DEFAULT 0, " +
                "new INTEGER DEFAULT 0, is_read INTEGER DEFAULT 0, subscription_id TEXT)",
        )
    }
    Robolectric.buildContentProvider(FakeHistory::class.java).create("call_log")
    Robolectric.buildContentProvider(FakeContacts::class.java).create(ContactsContract.AUTHORITY)
    val app = ApplicationProvider.getApplicationContext<PhoneApp>()
    shadowOf(app.getSystemService(TelephonyManager::class.java)).setSimCountryIso(country)
    shadowOf(app).grantPermissions(READ_CALL_LOG, WRITE_CALL_LOG, READ_CONTACTS, READ_PHONE_STATE, CALL_PHONE, POST_NOTIFICATIONS)
    shadowOf(app.getSystemService(RoleManager::class.java)).apply {
        addAvailableRole(RoleManager.ROLE_DIALER)
        if (isPhoneApp) addHeldRole(RoleManager.ROLE_DIALER)
    }
    return app
}

// A call that does what it is told, and remembers it
class FakeLine(override var info: Info, private val calls: phone.app.calls.Calls? = null) : Line {
    val asked = ArrayList<String>()

    private fun become(phase: Phase, what: String) {
        asked += what
        info = info.copy(phase = phase)
        calls?.changed()
    }

    override fun answer() = become(Phase.ACTIVE, "answer")
    override fun decline() = become(Phase.ENDED, "decline")
    override fun decline(text: String) = become(Phase.ENDED, "decline: $text")
    override fun hangUp() = become(Phase.ENDED, "hang up")
    override fun hold() = become(Phase.HELD, "hold")
    override fun resume() = become(Phase.ACTIVE, "resume")
    override fun join() = become(info.phase, "join")
    override fun separate() = become(info.phase, "separate")
    override fun startTone(key: Char) = become(info.phase, "tone $key")
    override fun stopTone() = become(info.phase, "quiet")
    override fun sendWaitingTones(yes: Boolean) = become(info.phase, "send $yes")
    override fun choose(sim: PhoneAccountHandle) = become(Phase.DIALING, "sim ${sim.id}")
}
