// Names by the keys of the dial pad: 2662 finds "Anna"
package phone.app.data

private const val LETTERS = "22233344455566677778889999"

// What stands on the keys
val keyLetters = mapOf('2' to "ABC", '3' to "DEF", '4' to "GHI", '5' to "JKL", '6' to "MNO", '7' to "PQRS", '8' to "TUV", '9' to "WXYZ")

// The keys of each word of a name, and the words after it: "Anna Maria" gives "266262742" and "62742".
// Letters without a key, for example Cyrillic ones, are left out.
fun keysOf(name: String): List<String> {
    val words = simple(name).split(' ', '-', '.', '(', ')', ',', '/').filter { it.isNotEmpty() }.map { word ->
        word.mapNotNull { letter ->
            when (letter) {
                in 'a'..'z' -> LETTERS[letter - 'a']
                in '0'..'9' -> letter
                else -> null
            }
        }.joinToString("")
    }
    return words.indices.map { words.drop(it).joinToString("") }.filter { it.isNotEmpty() }
}

// 0: no. The higher the better: the beginning of the name, then of any word.
fun matches(keys: List<String>, typed: String): Int = when {
    typed.isEmpty() -> 0
    keys.firstOrNull()?.startsWith(typed) == true -> 2
    keys.any { it.startsWith(typed) } -> 1
    else -> 0
}
