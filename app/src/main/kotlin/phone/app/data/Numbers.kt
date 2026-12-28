// "+358 40 1234567", "0401234567" and "040-123 4567" are the same number
package phone.app.data

import android.content.Context
import android.telephony.PhoneNumberFormattingTextWatcher
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import android.text.Selection
import android.text.SpannableStringBuilder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class Numbers(context: Context) {
    // The country of the SIM card: numbers without a country code are from there
    val region: String by lazy {
        val phone = context.getSystemService(TelephonyManager::class.java)
        val told = try {
            listOf(phone?.simCountryIso, phone?.networkCountryIso)
        } catch (_: RuntimeException) {
            emptyList()
        }
        (told + Locale.getDefault().country).firstOrNull { !it.isNullOrBlank() }?.uppercase(Locale.ROOT) ?: "FI"
    }

    // Android works it out each time, and a list asks for thousands
    private val keys = ConcurrentHashMap<String, String>()
    private val pretty = ConcurrentHashMap<String, String>()

    // The same for the same number, however it is written. Not to be shown.
    fun key(number: String): String = keys.getOrPut(number) {
        // Codes and names of companies stay as they are
        if (number.any { it == '*' || it == '#' || it.isLetter() }) number.trim()
        else PhoneNumberUtils.formatNumberToE164(number, region) ?: PhoneNumberUtils.normalizeNumber(number).ifEmpty { number.trim() }
    }

    fun pretty(number: String): String = pretty.getOrPut(number) { PhoneNumberUtils.formatNumber(number, region) ?: number }

    fun seriesOf(typed: String): Series? = seriesOf(typed) { PhoneNumberUtils.formatNumberToE164(it, region) }

    fun isIn(series: List<Series>, number: String) = isInSeries(series, number, key(number))

    // With the spaces it will have, while it is still being typed
    fun prettySoFar(number: String): String = try {
        val text = SpannableStringBuilder(number)
        Selection.setSelection(text, text.length)
        PhoneNumberFormattingTextWatcher(region).afterTextChanged(text)
        // Never another number than the one that was typed
        text.toString().takeIf { digits(it) == digits(number) } ?: number
    } catch (_: RuntimeException) {
        number
    }

    // Whether what was typed is a part of the number, with or without the country code
    fun contains(number: String, typed: String): Boolean {
        val part = digits(typed)
        if (part.isEmpty()) return false
        if (part in digits(number)) return true
        // "040" is "+358 40": without the 0, right after a country code of one to three digits
        if (part.length < 3 || part[0] != '0' || part[1] == '0') return false
        val full = key(number)
        return full.startsWith("+") && (2..4).any { full.startsWith(part.drop(1), it) }
    }
}

// For the lists: a number is not divided at the end of a line
fun together(number: String): String = number.replace(' ', '\u00A0')

// What can be dialed, without spaces and brackets
fun digits(number: String): String = number.filter { it.isDigit() || it in "+*#,;" }
