package se.copypasta.recipe

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import se.copypasta.recipe.Numbers.NUMBER
import se.copypasta.recipe.Numbers.VULGAR

/**
 * Multiplies the amounts in an ingredient line, in English or Swedish, for a different number of
 * servings. Numbers that are not amounts stay as they are: the size of a can, "2 cm pieces",
 * "70% chocolate", "150 g each".
 */
object IngredientScaler {

    fun scale(text: String, factor: Double): String {
        if (abs(factor - 1) < 0.001) return text
        val line = Numbers.normalise(text)
        val out = StringBuilder()
        var position = 0
        for (match in amountsToScale(line)) {
            out.append(line, position, match.range.first).append(scaled(match, factor))
            position = match.range.last + 1
        }
        return out.append(line, position, line.length).toString()
    }

    /** Whether [text] gives a weight or volume, which a reader has to scale on their own. */
    fun mentionsAmount(text: String): Boolean =
        AMOUNT.findAll(Numbers.normalise(text)).any { it.unit() in MEASURES }

    private fun MatchResult.unit() = groups[UNIT]?.value?.lowercase()

    private fun amountsToScale(line: String): List<MatchResult> {
        val chosen = mutableListOf<MatchResult>()
        for (match in AMOUNT.findAll(line)) {
            val unit = match.unit()
            val before = line.substring(0, match.range.first)
            val after = line.substring(match.range.last + 1)
            val scales = when {
                // "14-ounce can" is the size of the can.
                unit in MEASURES -> '-' !in match.groups[GAP]!!.value && !isSizeOfEach(line, chosen.firstOrNull(), before, after, match)
                unit != null -> false
                // A number without a unit counts something only where a count can stand.
                else -> COUNT_BEFORE.containsMatchIn(before) && after.isNotBlank()
            }
            if (scales) chosen += match
        }
        return chosen
    }

    /** True for the 400 g in "2 (400 g) cans", "2 x 400 g", "2 cans (400 g)" and "2 steaks, 400 g each". */
    private fun isSizeOfEach(line: String, first: MatchResult?, before: String, after: String, match: MatchResult): Boolean {
        if (EACH_AFTER.containsMatchIn(after) || EACH_BEFORE.containsMatchIn(before)) return true
        if (first == null || first.unit() != null) return false
        val between = line.substring(first.range.last + 1, match.range.first)
        return ADJACENT.matches(between) || CONTAINER.containsMatchIn(between) || CONTAINER_NEXT.containsMatchIn(after)
    }

    private fun scaled(match: MatchResult, factor: Double): String {
        val written = match.groups[FROM]!!.value
        val from = parse(written) ?: return match.value
        val to = match.groups[TO]?.let { parse(it.value) }
        var values = listOfNotNull(from, to).map { it * factor }
        var unit = match.groups[UNIT]?.value.orEmpty()
        val largest = values.max()
        when {
            unit.lowercase() in GRAMS && largest >= 1000 -> { values = values.map { it / 1000 }; unit = "kg" }
            unit.lowercase() == "kg" && largest < 1 -> { values = values.map { it * 1000 }; unit = "g" }
            unit.lowercase() in LITRES && largest < 1 -> { values = values.map { it * 10 }; unit = "dl" }
        }
        val numbers = values.map { format(it, unit.lowercase(), written) }.distinct()
        return numbers.joinToString("–") + match.groups[GAP]?.value.orEmpty() + unit
    }

    private fun parse(text: String): Double? = SWEDISH_NUMBERS[text.lowercase()] ?: Numbers.parseNumber(text)

    private fun format(value: Double, unit: String, written: String): String = when (unit) {
        in GRAMS, in MILLILITRES -> {
            val step = if (value < 5) 0.5 else if (value < 20) 1.0 else if (value < 250) 5.0 else 10.0
            decimal(maxOf((value / step).roundToInt() * step, step), 1, written)
        }
        in DECIMAL_UNITS -> {
            val quarters = value * 4
            val isQuarter = abs(quarters - quarters.roundToInt()) < 0.05 && quarters.roundToInt() > 0
            if (isQuarter && '.' !in written && ',' !in written && unit != "kg") fraction(value)
            else decimal(value, if (value < 1 || unit == "kg") 2 else 1, written)
        }
        else -> fraction(value)
    }

    private fun decimal(value: Double, decimals: Int, written: String): String {
        val text = String.format(Locale.ROOT, "%.${decimals}f", value)
        val short = if ('.' in text) text.trimEnd('0').trimEnd('.') else text
        return if (',' in written) short.replace('.', ',') else short
    }

    /** The closest amount that can be measured with spoons or cut by hand. */
    private fun fraction(value: Double): String {
        if (value >= 10) return value.roundToInt().toString()
        val whole = value.toInt()
        val (part, symbol) = FRACTIONS.filter { whole == 0 || it.second != "⅛" }.minBy { abs(it.first - (value - whole)) }
        return when {
            part == 1.0 -> "${whole + 1}"
            part == 0.0 && whole == 0 -> "⅛"
            whole == 0 -> symbol
            else -> "$whole $symbol".trim()
        }
    }

    private val FRACTIONS = listOf(
        0.0 to "", 1 / 8.0 to "⅛", 1 / 4.0 to "¼", 1 / 3.0 to "⅓", 1 / 2.0 to "½", 2 / 3.0 to "⅔", 3 / 4.0 to "¾", 1.0 to "",
    )

    private val GRAMS = setOf("g", "gr", "gram", "grams")
    private val MILLILITRES = setOf("ml", "cl")
    private val LITRES = setOf("l", "liter", "litre", "liters", "litres")
    private val DECIMAL_UNITS = LITRES + setOf("dl", "kg", "hg")
    private val SPOONS_AND_CUPS = setOf(
        "tbsp", "tbsps", "tbs", "tablespoon", "tablespoons", "tsp", "tsps", "teaspoon", "teaspoons",
        "msk", "tsk", "krm", "matsked", "matskedar", "tesked", "teskedar", "kryddmått",
        "cup", "cups", "oz", "ounce", "ounces", "lb", "lbs", "pound", "pounds", "pint", "pints", "quart", "quarts", "stick", "sticks",
    )
    private val MEASURES = GRAMS + MILLILITRES + DECIMAL_UNITS + SPOONS_AND_CUPS
    private val NOT_AMOUNTS = listOf(
        "%", "°", "cm", "mm", "inch", "inches", "\"", "x\\d", "min", "minutes?", "minuter", "hours?", "timm(?:e|ar)", "degrees?", "grader",
    )

    private val SWEDISH_NUMBERS = mapOf(
        "en halv" to 0.5, "ett halvt" to 0.5, "en" to 1.0, "ett" to 1.0, "två" to 2.0, "tre" to 3.0, "fyra" to 4.0, "fem" to 5.0, "sex" to 6.0,
    )

    // Group numbers in AMOUNT; names are avoided because support depends on the Android version.
    private const val FROM = 1
    private const val TO = 2
    private const val GAP = 3
    private const val UNIT = 4

    // "a pinch" is as vague for eight people as it is for four.
    private const val WORD =
        """(?:en halv|ett halvt|half an?|half|one|two|three|four|five|six|an?|en|ett|två|tre|fyra|fem|sex)(?=\s)""" +
            """(?!\s+(?:\w+\s+)?(?:pinch|handful|dash|splash|drizzle|sprinkle|little|few|bit|knob|nypa|näve|skvätt|gnutta|lite|klick|par)\b)"""

    private val AMOUNT = Regex(
        """(?<![\p{L}\d$VULGAR])(?<!\d[.,/])($NUMBER|$WORD)(?:\s*(?:-|–|—|\bto\b|\bor\b|\btill\b|\beller\b)\s*($NUMBER))?""" +
            """(?:([\s-]*)(${(MEASURES.sortedByDescending { it.length } + NOT_AMOUNTS).joinToString("|")})(?![\p{L}\d]))?""",
        RegexOption.IGNORE_CASE,
    )

    private val COUNT_BEFORE = Regex(
        """(?:^\s*(?:ca\.?|cirka|circa|about|around|approx(?:imately|\.)?|ungefär|~)?|\b(?:of|av|från|from|plus|and|och|samt)|[+&])\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val EACH_AFTER = Regex("""^\s*(?:each|apiece|per\b|/|styck|vardera|st\b)""", RegexOption.IGNORE_CASE)
    private val EACH_BEFORE = Regex("""(?:\d\s*[x×]|[x×à@]|\bá|\ba|\beach|\bper)\s*(?:(?:ca|about)\.?\s*)?$""", RegexOption.IGNORE_CASE)
    private val ADJACENT = Regex("""\s*(?:[(x×]|st)?\s*""", RegexOption.IGNORE_CASE)
    private const val CONTAINERS =
        """(?:cans?|tins?|jars?|packages?|packets?|packs?|pkgs?|bags?|box(?:es)?|bottles?|cartons?|containers?|tubs?|blocks?|burk(?:ar)?|förp(?:ackning(?:ar)?)?|paket|pkt|påsar?|påse|flask(?:a|or)|ask(?:ar)?|tub(?:er)?)\b"""
    private val CONTAINER = Regex("\\b$CONTAINERS", RegexOption.IGNORE_CASE)
    private val CONTAINER_NEXT = Regex("^[\\s)-]*$CONTAINERS", RegexOption.IGNORE_CASE)
}
