package se.copypasta.recipe

/** Reads the ways recipes write a number: "2", "1.5", "1,5", "1/2", "1 1/2", "1½", "half a". */
internal object Numbers {
    const val VULGAR = "½⅓⅔¼¾⅕⅖⅗⅘⅙⅚⅛⅜⅝⅞"
    private val VULGAR_VALUES = mapOf(
        '½' to 1 / 2.0, '⅓' to 1 / 3.0, '⅔' to 2 / 3.0, '¼' to 1 / 4.0, '¾' to 3 / 4.0,
        '⅕' to 1 / 5.0, '⅖' to 2 / 5.0, '⅗' to 3 / 5.0, '⅘' to 4 / 5.0, '⅙' to 1 / 6.0,
        '⅚' to 5 / 6.0, '⅛' to 1 / 8.0, '⅜' to 3 / 8.0, '⅝' to 5 / 8.0, '⅞' to 7 / 8.0,
    )
    private val WORD_VALUES = mapOf(
        "a" to 1.0, "an" to 1.0, "one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0,
        "six" to 6.0, "eight" to 8.0, "half" to 0.5, "quarter" to 0.25,
    )

    private const val FRACTION = """(?:\d{1,2}/\d{1,2}|[$VULGAR])"""
    const val NUMBER =
        """(?:\d{1,2}(?:\s*(?:-|and|&)\s*|\s+)?[$VULGAR]|\d{1,2}(?:\s*-\s*|\s+(?:and|&)\s+|\s+)\d{1,2}/\d{1,2}|$FRACTION|\d+(?:[.,]\d{1,2})?(?![\d/])|\.\d+)"""
    const val WORD_NUMBER =
        """(?:one and a half|(?:a |one )?half(?: an?)?|(?:a |one )?quarter(?: of)?(?: an?)?|an?|one|two|three|four|five|six|eight)(?=[\s-])"""

    fun parseNumber(raw: String): Double? {
        val text = raw.trim().lowercase()
        if (text == "one and a half") return 1.5
        if ("half" in text) return 0.5
        if ("quarter" in text) return 0.25
        WORD_VALUES[text]?.let { return it }
        var total = 0.0
        val fraction = Regex("""(\d+)/(\d+)$""").find(text)
        var whole = text
        if (fraction != null) {
            val (top, bottom) = fraction.destructured
            if (bottom.toInt() == 0) return null
            total = top.toDouble() / bottom.toInt()
            whole = text.substring(0, fraction.range.first)
        } else if (text.last() in VULGAR_VALUES) {
            total = VULGAR_VALUES.getValue(text.last())
            whole = text.dropLast(1)
        }
        whole = whole.replace(Regex("""[\s&-]|and"""), "").replace(',', '.')
        return if (whole.isEmpty()) total else whole.toDoubleOrNull()?.plus(total)
    }

    fun normalise(text: String): String = text
        .replace('\u2044', '/')
        .replace(Regex("[\u00A0\u2007\u2009\u200A\u202F]"), " ")
        .replace(Regex("[\u2010\u2011]"), "-")
        .replace(Regex("[º˚]"), "°")
        .replace(Regex("[″”“]"), "\"")
}
