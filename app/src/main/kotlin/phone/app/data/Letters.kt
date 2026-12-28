// Search that takes "Jose" and "José" for the same word
package phone.app.data

import java.text.Normalizer

// Latin, Greek and Cyrillic letters. In other scripts a mark can make a letter of its own.
private val scripts = listOf(0xC0..0x24F, 0x370..0x52F, 0x1E00..0x1FFF)

// Accents that are written as a sign of their own, after the letter
private const val FIRST_MARK = 0x300
private const val LAST_MARK = 0x36F

// Letters that Unicode doesn't take apart
private val others = mapOf('ø' to 'o', 'đ' to 'd', 'ħ' to 'h', 'ł' to 'l', 'ŧ' to 't', 'ı' to 'i', 'ς' to 'σ').entries.associate { it.key.code to it.value.code }

private fun plain(c: Int): Int {
    val small = Character.toLowerCase(c)
    val apart = Normalizer.normalize(String(Character.toChars(small)), Normalizer.Form.NFD).codePoints().toArray().filterNot { it in FIRST_MARK..LAST_MARK }
    val letter = apart.singleOrNull() ?: small
    return others[letter] ?: letter
}

// Worked out once: a search looks at millions of letters
private val table: IntArray by lazy { IntArray(0x2000) { c -> if (scripts.any { c in it }) plain(c) else Character.toLowerCase(c) } }

// The small letters of a text without their accents, and where each one began
private class Simple(text: String) {
    val letters = IntArray(text.length)
    val from = IntArray(text.length + 1)
    var size = 0

    init {
        val table = table
        var at = 0
        while (at < text.length) {
            val c = text.codePointAt(at)
            if (c !in FIRST_MARK..LAST_MARK) {
                letters[size] = if (c < table.size) table[c] else Character.toLowerCase(c)
                from[size++] = at
            }
            at += Character.charCount(c)
        }
        from[size] = text.length
    }
}

// The words as they are compared. Empty: there is nothing to look for.
fun simple(words: String): String = Simple(words).let { String(it.letters, 0, it.size) }

// Where the words are in the text, one after the other
fun places(text: String, words: String): List<IntRange> {
    val wanted = Simple(words)
    if (wanted.size == 0) return emptyList()
    val all = Simple(text)
    var found: ArrayList<IntRange>? = null
    var at = 0
    while (at + wanted.size <= all.size) {
        var same = 0
        while (same < wanted.size && all.letters[at + same] == wanted.letters[same]) same++
        if (same == wanted.size) {
            found = (found ?: ArrayList()).apply { add(all.from[at] until all.from[at + same]) }
            at += same
        } else {
            at++
        }
    }
    return found.orEmpty()
}
