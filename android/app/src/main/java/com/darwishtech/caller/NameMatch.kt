package com.darwishtech.caller

/**
 * Finds a name however it is spelled: "mohamed", "Muhammad" and "محمد" all match each other.
 * Both scripts are reduced to their consonants, because short vowels are not written in Arabic and
 * vary freely in Latin spelling.
 */
object NameMatch {
    private val arabic = mapOf(
        'ب' to "b", 'پ' to "b", 'ت' to "t", 'ث' to "t", 'ج' to "g", 'ح' to "h", 'خ' to "x", 'د' to "d", 'ذ' to "z", 'ر' to "r",
        'ز' to "z", 'س' to "s", 'ش' to "c", 'ص' to "s", 'ض' to "d", 'ط' to "t", 'ظ' to "z", 'غ' to "g", 'ف' to "f", 'ڤ' to "f",
        'ق' to "k", 'ك' to "k", 'گ' to "g", 'ل' to "l", 'م' to "m", 'ن' to "n", 'ه' to "h",
    )
    private val latinPairs = mapOf("sh" to "c", "ch" to "c", "kh" to "x", "gh" to "g", "th" to "t", "dh" to "z", "ph" to "f")
    private val latin = mapOf('q' to "k", 'c' to "k", 'j' to "g", 'v' to "f", 'p' to "b")
    private const val SILENT = "aeiouyw"

    internal fun skeleton(word: String): String {
        val out = StringBuilder()
        val text = word.lowercase()
        var i = 0
        while (i < text.length) {
            val pair = latinPairs[text.substring(i, minOf(i + 2, text.length))]
            val c = text[i]
            when {
                pair != null -> { out.append(pair); i++ }
                c in 'a'..'z' -> if (c !in SILENT) out.append(latin[c] ?: c)
                else -> arabic[c]?.let(out::append)
            }
            i++
        }
        // Latin spelling doubles letters freely, and a final h is usually ة, which has no sound of its own.
        val single = out.replace(Regex("(.)\\1+"), "$1")
        return if (single.length > 2) single.removeSuffix("h") else single
    }

    private fun words(text: String) = text.split(Regex("[\\s\\-_.،,]+")).filter { it.isNotEmpty() }

    private fun plain(text: String) = text.lowercase().replace(Regex("[\\u064B-\\u0652ـ]"), "")
        .replace(Regex("[أإآٱ]"), "ا").replace('ى', 'ي').replace('ة', 'ه')

    fun matches(name: String, query: String): Boolean {
        val wanted = words(query)
        if (wanted.isEmpty()) return false
        if (plain(name).contains(plain(query.trim()))) return true
        val have = words(name).map(::skeleton)
        return wanted.map(::skeleton).all { w -> w.isNotEmpty() && have.any { it == w || (w.length >= 2 && it.startsWith(w)) } }
    }
}
