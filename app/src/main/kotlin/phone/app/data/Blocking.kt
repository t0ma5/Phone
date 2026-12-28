// The list of blocked numbers is Android's, and Messages uses it too. Only the phone app and the SMS app may change it.
package phone.app.data

import android.content.Context
import android.provider.BlockedNumberContract
import android.provider.BlockedNumberContract.BlockedNumbers
import androidx.core.content.contentValuesOf

// These wait for Android: not on the main thread

fun isBlocked(context: Context, number: String): Boolean = try {
    number.isNotEmpty() && BlockedNumberContract.canCurrentUserBlockNumbers(context) && BlockedNumberContract.isBlocked(context, number)
} catch (_: RuntimeException) {
    false
}

// false: Android didn't do it
fun block(context: Context, number: String, on: Boolean): Boolean = try {
    if (on) {
        context.contentResolver.insert(BlockedNumbers.CONTENT_URI, contentValuesOf(BlockedNumbers.COLUMN_ORIGINAL_NUMBER to number)) != null
    } else {
        BlockedNumberContract.unblock(context, number) > 0
    }
} catch (_: RuntimeException) {
    false
}
