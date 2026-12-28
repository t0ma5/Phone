// Numbers that begin the same: spam often comes from a whole series of them
package phone.app.data

// start: with the country code, "+44203". typed: as it was written, "020 3".
data class Series(val start: String, val typed: String)

// A whole country is too much: "+44 20" is the least
private const val SHORTEST = 3
private const val SHORTEST_ABROAD = 5

// null: it isn't clear which country it is, or it is too short.
// international: what Android makes of a whole number, null if there is no such number.
fun seriesOf(typed: String, international: (String) -> String?): Series? {
    val clean = digits(typed).filter { it.isDigit() || it == '+' }.let { if (it.startsWith("00")) "+" + it.drop(2) else it }
    val shown = typed.trim()
    if (clean.startsWith("+")) {
        return if (clean.length < SHORTEST_ABROAD || clean.drop(1).any { !it.isDigit() }) null else Series(clean, shown)
    }
    if (clean.length < SHORTEST || clean.any { !it.isDigit() }) return null
    // Android only knows the country code of whole numbers, so the end is made up
    for (length in clean.length..13) for (filler in listOf('0', '2', '5')) {
        val whole = clean.padEnd(length, filler)
        val full = international(whole) ?: continue
        // Most countries leave out the 0 at the beginning then
        for (cut in 0..1) {
            if (cut == 1 && !clean.startsWith("0")) continue
            if (full.endsWith(whole.drop(cut))) return Series(full.dropLast(whole.length - cut) + clean.drop(cut), shown)
        }
    }
    return null
}

// key: as Numbers.key makes it. Forged numbers often don't exist, and then Android gives them no country code, so what was typed counts too.
fun isInSeries(series: List<Series>, number: String, key: String): Boolean {
    val plain = digits(number)
    return series.any { one -> key.startsWith(one.start) || (!key.startsWith("+") && plain.startsWith(digits(one.typed))) }
}
