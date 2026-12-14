package app.abfahrt.data

import java.text.Normalizer as Unicode

/**
 * Text normalisation shared with the build pipeline (tools/build-transit/transit/normalize.py).
 * Both run against tools/build-transit/shared/normalize-vectors.json. Change them together.
 */
object Normalizer {
    private val leading = setOf("s", "u", "berlin")

    fun normalize(text: String, longUmlauts: Boolean = false): String = words(text, longUmlauts).joinToString(" ")

    /** [normalize], without "via ..." and with every "strasse" ending written as "str". */
    fun normalizeDirection(text: String): String {
        var words = words(text, false)
        val via = words.drop(1).indexOf("via")
        if (via >= 0) words = words.take(via + 1)
        return words.joinToString(" ") { if (it.endsWith("strasse")) it.dropLast(4) else it }
    }

    private fun words(text: String, longUmlauts: Boolean): List<String> {
        val lower = Unicode.normalize(text, Unicode.Form.NFC).lowercase()
        val mapped = StringBuilder(lower.length + 8)
        var i = 0
        while (i < lower.length) {
            val c = lower[i]
            if (c == '[') {
                val close = lower.indexOf(']', i)
                if (close >= 0) {
                    mapped.append(' ')
                    i = close + 1
                    continue
                }
            }
            when (c) {
                'ä' -> mapped.append(if (longUmlauts) "ae" else "a")
                'ö' -> mapped.append(if (longUmlauts) "oe" else "o")
                'ü' -> mapped.append(if (longUmlauts) "ue" else "u")
                'ß' -> mapped.append("ss")
                else -> mapped.append(c)
            }
            i++
        }
        val out = ArrayList<String>()
        val word = StringBuilder()
        for (c in Unicode.normalize(mapped, Unicode.Form.NFD)) {
            if (c in 'a'..'z' || c in '0'..'9') {
                word.append(c)
            } else if (Character.getType(c) != Character.NON_SPACING_MARK.toInt() && word.isNotEmpty()) {
                out += word.toString()
                word.clear()
            }
        }
        if (word.isNotEmpty()) out += word.toString()
        while (out.size > 1 && out.first() in leading) out.removeAt(0)
        while (out.size > 1 && out.last() == "berlin") out.removeAt(out.lastIndex)
        return if (out.size > 1) out.filter { it != "bhf" }.ifEmpty { out } else out
    }
}
