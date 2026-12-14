package com.movexa.app.data

import java.util.regex.Pattern

/**
 * Unpacks Dean Edwards packed JavaScript (eval(function(p,a,c,k,e,d)...))
 * commonly used by video embed players, matching CloudStream's JsUnpacker.
 */
object JsUnpacker {
    private val PACKED_REGEX = Pattern.compile(
        "\\}\\s*\\(\\s*'(.*?)'\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*'(.*?)'\\.split\\('\\|'\\)",
        Pattern.DOTALL,
    )

    fun detect(script: String): Boolean =
        script.contains("eval(function(p,a,c,k,e,")

    fun unpack(script: String): String? {
        if (!detect(script)) return null
        val matcher = PACKED_REGEX.matcher(script)
        if (!matcher.find()) return null

        val payload = matcher.group(1)?.replace("\\'", "'") ?: return null
        val radix = matcher.group(2)?.toIntOrNull() ?: return null
        val count = matcher.group(3)?.toIntOrNull() ?: return null
        val symtab = matcher.group(4)?.split("|") ?: return null
        if (symtab.size != count) return null

        val wordRegex = Regex("\\b\\w+\\b")
        return wordRegex.replace(payload) { match ->
            val word = match.value
            val index = decodeBase(word, radix)
            if (index != null && index in symtab.indices && symtab[index].isNotEmpty()) {
                symtab[index]
            } else {
                word
            }
        }
    }

    private fun decodeBase(word: String, radix: Int): Int? {
        if (radix <= 36) return word.toIntOrNull(radix)
        val alphabet = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
        var result = 0
        for (ch in word) {
            val idx = alphabet.indexOf(ch)
            if (idx < 0 || idx >= radix) return null
            result = result * radix + idx
        }
        return result
    }
}
