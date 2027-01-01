package se.copypasta.recipe

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Rewrites US and imperial amounts in recipe text as metric and leaves everything else alone.
 *
 * Teaspoons and tablespoons are kept, because they are the same size in metric kitchens. Where the
 * page already gives a metric amount, as in "1 cup (240 ml)", that one is used as written.
 */
class MetricConverter(private val bareDegreesAreFahrenheit: Boolean = false) {

    fun ingredient(text: String): String = convert(text, isIngredient = true)

    fun step(text: String): String = convert(text, isIngredient = false)

    private enum class Kind { MASS, VOLUME, LENGTH, TEMPERATURE }

    /** [toBase] is grams, millilitres or centimetres per unit. Temperatures ignore it. */
    private enum class Unit(val kind: Kind, val metric: Boolean, val toBase: Double) {
        CUP(Kind.VOLUME, false, 240.0),
        FLUID_OUNCE(Kind.VOLUME, false, 29.57),
        PINT(Kind.VOLUME, false, 473.0),
        QUART(Kind.VOLUME, false, 946.0),
        GALLON(Kind.VOLUME, false, 3785.0),
        OUNCE(Kind.MASS, false, 28.35),
        POUND(Kind.MASS, false, 453.6),
        STICK(Kind.MASS, false, 113.0),
        INCH(Kind.LENGTH, false, 2.54),
        FAHRENHEIT(Kind.TEMPERATURE, false, 1.0),
        GRAM(Kind.MASS, true, 1.0),
        KILOGRAM(Kind.MASS, true, 1000.0),
        MILLILITRE(Kind.VOLUME, true, 1.0),
        CENTILITRE(Kind.VOLUME, true, 10.0),
        DECILITRE(Kind.VOLUME, true, 100.0),
        LITRE(Kind.VOLUME, true, 1000.0),
        MILLIMETRE(Kind.LENGTH, true, 0.1),
        CENTIMETRE(Kind.LENGTH, true, 1.0),
        CELSIUS(Kind.TEMPERATURE, true, 1.0),
    }

    private class Amount(
        val range: IntRange,
        val values: List<Double>,
        /** What goes between the values: a dash for "1-2 cups", an x for "9x13 inch". */
        val joiner: String,
        val unit: Unit,
        /** The amount as the page wrote it. */
        val written: String,
    ) {
        /** Comparable size; for temperatures this is degrees Celsius. */
        val size: Double
            get() = when (unit) {
                Unit.FAHRENHEIT -> toCelsius(values.first())
                // Pans are listed as both 9x13 and 13x9, so compare the sum of the sides.
                else -> (if (joiner == "x") values.sum() else values.first()) * unit.toBase
            }
    }

    private fun convert(raw: String, isIngredient: Boolean): String {
        val normalised = normalise(raw)
        val text = if (isIngredient) preferMetricInLaterParenthesis(normalised) else normalised

        val amounts = findAmounts(text, isIngredient)
        if (amounts.none { !it.unit.metric }) return if (text == normalised) raw else text

        val out = StringBuilder()
        var position = 0
        var index = 0
        while (index < amounts.size) {
            val group = mutableListOf(amounts[index])
            while (index + group.size < amounts.size &&
                areEquivalent(text, group.last(), amounts[index + group.size])
            ) {
                group += amounts[index + group.size]
            }
            index += group.size
            if (group.all { it.unit.metric }) continue

            val best = group.minBy { preference(it) }
            out.append(text, position, group.first().range.first)
            position = group.last().range.last + 1

            // "1 cup (240 ml)" swallowed the opening bracket, so the closing one has to go too.
            val swallowed = text.substring(group.first().range.last + 1, max(group.last().range.first, group.first().range.last + 1))
            var leftover = ""
            val open = swallowed.count { it in "([" } - swallowed.count { it in ")]" }
            if (open > 0) {
                val close = text.indexOfAny(charArrayOf(')', ']'), position)
                if (close >= 0) {
                    leftover = text.substring(position, close).trim().trimStart(',', ';', '/').trim()
                    position = close + 1
                }
            }
            val name = text.substring(position)
            out.append(if (best.unit.metric) best.written else render(best, name))
            if (leftover.isNotEmpty()) out.append(" (").append(leftover).append(')')
        }
        out.append(text, position, text.length)
        return out.toString().replace(Regex(" {2,}"), " ").trim()
    }

    /** Lower is better. A printed metric amount beats anything worked out here. */
    private fun preference(amount: Amount): Int = when {
        amount.unit.metric && amount.unit.kind == Kind.MASS -> 0
        amount.unit.metric -> 1
        amount.unit.kind == Kind.MASS -> 2
        else -> 3
    }

    /** Whether [second] only repeats [first] in another unit, as in "8 oz (225 g)" or "180C/350F". */
    private fun areEquivalent(text: String, first: Amount, second: Amount): Boolean {
        val between = text.substring(first.range.last + 1, second.range.first)
        if (!EQUIVALENT_SEPARATOR.matches(between)) return false
        return sameQuantity(first, second)
    }

    private fun sameQuantity(first: Amount, second: Amount): Boolean {
        val a = first.unit.kind
        val b = second.unit.kind
        if (a == Kind.TEMPERATURE && b == Kind.TEMPERATURE) return abs(first.size - second.size) <= 12
        if (a == b) return first.size / second.size in 0.75..1.34
        // A cup of something weighs between 0.1 g/ml (leafy herbs) and 1.6 g/ml (syrup).
        if (a == Kind.VOLUME && b == Kind.MASS) return second.size / first.size in 0.06..1.6
        if (a == Kind.MASS && b == Kind.VOLUME) return first.size / second.size in 0.06..1.6
        return false
    }

    /** Turns "2 cups flour (250 g)" into "250 g flour", so the printed weight is used. */
    private fun preferMetricInLaterParenthesis(text: String): String {
        val amounts = findAmounts(text, isIngredient = true)
        if (amounts.size != 2) return text
        val (first, second) = amounts
        if (first.unit.metric || first.unit.kind == Kind.LENGTH || first.unit.kind == Kind.TEMPERATURE) return text
        if (second.unit.kind != Kind.MASS && !(second.unit.metric && second.unit.kind == Kind.VOLUME)) return text
        if (text.substring(0, first.range.first).isNotBlank() || !sameQuantity(first, second)) return text

        val open = OPEN_BEFORE.find(text.substring(0, second.range.first)) ?: return text
        val close = CLOSE_AFTER.find(text.substring(second.range.last + 1)) ?: return text
        val name = text.substring(first.range.last + 1, open.range.first)
        val rest = text.substring(second.range.last + 1 + close.range.last + 1)
        if (name.isBlank()) return text
        return second.written + name + rest
    }

    private fun findAmounts(text: String, isIngredient: Boolean): List<Amount> {
        val found = mutableListOf<Amount>()
        fun add(amount: Amount) {
            if (found.none { it.range.first <= amount.range.last && amount.range.first <= it.range.last }) {
                found += amount
            }
        }

        for (match in DIMENSIONS.findAll(text)) {
            val values = Regex(NUMBER).findAll(match.groups[1]!!.value).mapNotNull { parseNumber(it.value) }.toList()
            val unit = if (match.groups[2] != null) Unit.CENTIMETRE else Unit.INCH
            add(Amount(match.range, values, "x", unit, match.value))
        }
        for (match in AMOUNT.findAll(text)) {
            val unit = unitOf(match, text, isIngredient) ?: continue
            val from = parseNumber(match.groups[FROM]!!.value) ?: continue
            val to = match.groups[TO]?.let { parseNumber(it.value) }
            add(Amount(match.range, listOfNotNull(from, to), "–", unit, match.value.trim()))
        }
        for (match in BARE_DEGREES.findAll(text)) {
            val from = match.groups[FROM]!!.value.toDouble()
            val to = match.groups[TO]?.value?.toDouble()
            // No oven goes to 275 °C and few recipes ask for 275 °F or less without saying which.
            val turning = TURNING.containsMatchIn(text.substring(0, match.range.first))
            val fahrenheit = from >= 300 || (bareDegreesAreFahrenheit && from >= 140 && !turning)
            if (fahrenheit) add(Amount(match.range, listOfNotNull(from, to), "–", Unit.FAHRENHEIT, match.value))
        }
        return joinPoundsAndOunces(text, found.sortedBy { it.range.first })
    }

    /** Reads "1 lb 8 oz" as a single weight. */
    private fun joinPoundsAndOunces(text: String, amounts: List<Amount>): List<Amount> {
        val joined = mutableListOf<Amount>()
        for (amount in amounts) {
            val previous = joined.lastOrNull()
            if (previous != null && previous.unit == Unit.POUND && amount.unit == Unit.OUNCE &&
                previous.values.size == 1 && amount.values.size == 1 && amount.values[0] < 16 &&
                JOINS_OUNCES.matches(text.substring(previous.range.last + 1, amount.range.first))
            ) {
                val range = previous.range.first..amount.range.last
                joined[joined.lastIndex] =
                    Amount(range, listOf(previous.values[0] * 16 + amount.values[0]), "–", Unit.OUNCE, text.substring(range))
            } else {
                joined += amount
            }
        }
        return joined
    }

    private fun unitOf(match: MatchResult, text: String, isIngredient: Boolean): Unit? {
        fun has(name: String) = match.isUnit(name)
        val after = text.substring(match.range.last + 1)
        // "a cup" is an amount, but "a C" or "a g" is not.
        val singleLetter = has("c") || has("g") || has("l") || has("fahrenheit") || has("celsius")
        if (singleLetter && match.groups[FROM]!!.value.first().isLetter()) return null
        return when {
            has("floz") -> Unit.FLUID_OUNCE
            // "12-cup muffin tin" is a number of holes, not an amount.
            has("cup") -> Unit.CUP.takeUnless { MUFFIN_TIN.containsMatchIn(after) }
            has("c") -> Unit.CUP.takeIf { isIngredient }
            has("pint") -> Unit.PINT
            has("quart") -> Unit.QUART
            has("gallon") -> Unit.GALLON
            has("ounce") -> Unit.OUNCE
            has("pound") -> Unit.POUND
            has("stick") -> Unit.STICK.takeIf { BUTTER.containsMatchIn(text) && !NOT_BUTTER_STICK.containsMatchIn(after) }
            has("inch") -> Unit.INCH
            has("fahrenheit") -> Unit.FAHRENHEIT
            has("celsius") -> Unit.CELSIUS
            has("kg") -> Unit.KILOGRAM
            has("g") -> Unit.GRAM
            has("ml") -> Unit.MILLILITRE
            has("cl") -> Unit.CENTILITRE
            has("dl") -> Unit.DECILITRE
            has("l") -> Unit.LITRE
            has("mm") -> Unit.MILLIMETRE
            has("cm") -> Unit.CENTIMETRE
            else -> null
        }
    }

    private fun render(amount: Amount, name: String): String = when (amount.unit.kind) {
        Kind.MASS -> mass(amount.values.map { it * amount.unit.toBase })
        Kind.VOLUME -> {
            val perCup = if (amount.unit == Unit.FLUID_OUNCE) null else IngredientWeights.gramsPerCup(ingredientName(name))
            if (perCup != null) mass(amount.values.map { it * amount.unit.toBase / Unit.CUP.toBase * perCup })
            else volume(amount.values.map { it * amount.unit.toBase })
        }
        Kind.LENGTH -> length(amount.values.map { it * amount.unit.toBase }, amount.joiner)
        Kind.TEMPERATURE -> amount.values.joinToString("–") { oven(it).toString() } + " °C"
    }

    /** The words that name the ingredient: up to the first comma, bracket or end of sentence. */
    private fun ingredientName(after: String): String =
        after.replace(Regex("""^\s*\([^)]*\)"""), "")
            .replace(PLUS_SPOONS, "")
            .split(Regex("""[,(;.]|\b(?:and|plus|with|into|to|for|until)\b"""), limit = 2).first()

    private fun mass(grams: List<Double>): String =
        if (grams.max() >= 1000) grams.joinToString("–") { number(round(it / 1000, 0.05), 2) } + " kg"
        else grams.joinToString("–") {
            number(round(it, if (it < 20) 1.0 else if (it < 250) 5.0 else 10.0), 0)
        } + " g"

    private fun volume(ml: List<Double>): String = when {
        ml.max() >= 1000 -> ml.joinToString("–") { number(it / 1000, 1) } + " l"
        ml.max() >= 100 -> ml.joinToString("–") { number(it / 100, 1) } + " dl"
        else -> ml.joinToString("–") { number(round(it, 5.0), 0) } + " ml"
    }

    private fun length(cm: List<Double>, joiner: String): String =
        if (cm.max() < 1) cm.joinToString(joiner) { number(max(1.0, it * 10), 0) } + " mm"
        else cm.joinToString(joiner) { number(round(it, if (it < 2) 0.1 else if (it < 10) 0.5 else 1.0), 1) } + " cm"

    private fun oven(fahrenheit: Double): Int = when {
        fahrenheit == 400.0 -> 200 // The usual setting; 204 would round to 205.
        fahrenheit < 250 -> toCelsius(fahrenheit).roundToInt() // Meat and sugar need the exact figure.
        else -> round(toCelsius(fahrenheit), 5.0).roundToInt()
    }

    private fun round(value: Double, step: Double): Double = (value / step).roundToInt() * step

    private fun number(value: Double, decimals: Int): String =
        String.format(Locale.ROOT, "%.${decimals}f", value).let {
            if ('.' in it) it.trimEnd('0').trimEnd('.') else it
        }

    companion object {
        /** Whether a recipe uses US measures, which tells what "bake at 250 degrees" means. */
        fun looksAmerican(lines: List<String>): Boolean {
            val text = lines.joinToString("\n") { normalise(it) }
            val units = AMOUNT.findAll(text).toList()
            fun count(vararg names: String) = units.count { match -> names.any { match.isUnit(it) } }
            if (count("celsius") > 0) return false
            return count("fahrenheit") > 0 || count("cup", "ounce", "pound", "stick") > count("g", "kg", "ml", "dl", "l")
        }

        private fun toCelsius(fahrenheit: Double) = (fahrenheit - 32) * 5 / 9

        private const val VULGAR = "½⅓⅔¼¾⅕⅖⅗⅘⅙⅚⅛⅜⅝⅞"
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
        private const val NUMBER =
            """(?:\d{1,2}(?:\s*(?:-|and|&)\s*|\s+)?[$VULGAR]|\d{1,2}(?:\s*-\s*|\s+(?:and|&)\s+|\s+)\d{1,2}/\d{1,2}|$FRACTION|\d+(?:[.,]\d{1,2})?(?![\d/])|\.\d+)"""
        private const val WORD_NUMBER =
            """(?:one and a half|(?:a |one )?half(?: an?)?|(?:a |one )?quarter(?: of)?(?: an?)?|an?|one|two|three|four|five|six|eight)(?=[\s-])"""

        private fun parseNumber(raw: String): Double? {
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

        private fun normalise(text: String): String = text
            .replace('\u2044', '/')
            .replace(Regex("[\u00A0\u2007\u2009\u200A\u202F]"), " ")
            .replace(Regex("[\u2010\u2011]"), "-")
            .replace(Regex("[º˚]"), "°")
            .replace(Regex("[″”“]"), "\"")

        // An abbreviation's full stop belongs to it only when the sentence goes on after it.
        private const val DOT = """(?:\.(?=\s*(?:(?-i:\p{Ll})|[\d(/,)])|\s*$))?"""
        private const val END = """(?![\p{L}\d])"""

        private const val DEGREE = """(?:°|degrees?|deg\.?)"""

        private val UNIT_PATTERNS = linkedMapOf(
            "fahrenheit" to """$DEGREE?\s*(?:fahrenheit|F)$END""",
            "celsius" to """$DEGREE?\s*(?:celsius|centigrade)$END|$DEGREE\s*C$END|(?<=\d{3}\s?)C$END""",
            "floz" to """(?:fl|fluid)\.?[\s-]*(?:oz|ounces?)$END$DOT""",
            "cup" to """cups?$END""",
            "c" to """c$END$DOT""",
            "pint" to """(?:pints?|pts?)$END$DOT""",
            "quart" to """(?:quarts?|qts?)$END$DOT""",
            "gallon" to """(?:gallons?|gals?)$END$DOT""",
            "ounce" to """(?:ounces?|oz)$END$DOT""",
            "pound" to """(?:pounds?|lbs?)$END$DOT""",
            "stick" to """sticks?$END""",
            "inch" to """inch(?:es)?$END|"(?=[\s,.)x-]|$)|in\.(?=\s*(?:(?-i:\p{Ll})|\())|(?<=\d-)in$END""",
            "kg" to """(?:kg|kilos?|kilograms?)$END""",
            "g" to """(?:g|gr|grams?|grammes?)$END""",
            "ml" to """(?:ml|millilit(?:er|re)s?)$END""",
            "cl" to """cl$END""",
            "dl" to """dl$END""",
            "l" to """(?:l|lit(?:er|re)s?)$END""",
            "mm" to """mm$END""",
            "cm" to """(?:cm|centimet(?:er|re)s?)$END""",
        )

        // Groups are looked up by number, because lookup by name depends on the Android version.
        // None of the patterns above may therefore contain capturing groups of their own.
        private const val FROM = 1
        private const val TO = 2
        private val UNIT_GROUPS = UNIT_PATTERNS.keys.withIndex().associate { (index, name) -> name to index + 3 }

        private fun MatchResult.isUnit(name: String) = groups[UNIT_GROUPS.getValue(name)] != null

        private val AMOUNT = Regex(
            """(?:(?<=\dx)|(?<![\p{L}\d$VULGAR])(?<!\d[.,/])(?<!\.))($NUMBER|$WORD_NUMBER)""" +
                """(?:\s*(?:[°"]|degrees?)?\s*(?:-\s*to\b|-|–|—|\bto\b|\bor\b)\s*($NUMBER|$WORD_NUMBER))?""" +
                """[\s-]*(?:(?:heaping|heaped|packed|lightly packed|firmly packed|level|full|large)\s+)?""" +
                "(?:" +
                UNIT_PATTERNS.values.joinToString("|") { "($it)" } +
                ")",
            RegexOption.IGNORE_CASE,
        )

        private val DIMENSIONS = Regex(
            """(?<![\d/.])($NUMBER(?:\s*-?(?:"|inch(?:es)?|in\.?|cm)?-?\s*(?:x|×|by)\s*-?\s*$NUMBER){1,2})""" +
                """[\s-]*(?:(?:"|inch(?:es)?\b|in\.(?=\s*(?-i:\p{Ll}))|(?<=-)in\b)|(cm\b))""",
            RegexOption.IGNORE_CASE,
        )

        private val BARE_DEGREES = Regex(
            """(?<![\d/.])(\d{3})(?:\s*(?:-|–|to)\s*(\d{3}))?(?:\s*°|\s+degrees?\b)(?!\s*[CF]\b)""",
            RegexOption.IGNORE_CASE,
        )

        private val EQUIVALENT_SEPARATOR = Regex(
            """\s*(?:[(\[/|=;,]|\s-\s|,?\s*\bor\b)\s*(?:(?:or|about|approx(?:imately|\.)?|around|roughly|[~≈])\s*)*""",
            RegexOption.IGNORE_CASE,
        )
        private val JOINS_OUNCES = Regex("""[\s,]*(?:and\s+)?""", RegexOption.IGNORE_CASE)
        private val TURNING = Regex("""\b(?:rotat|turn|flip|spin)\w*[^.]*$""", RegexOption.IGNORE_CASE)
        private val PLUS_SPOONS = Regex(
            """^\s*(?:plus|and|\+)\s+(?:$NUMBER|$WORD_NUMBER)\s*(?:tbsps?|tablespoons?|tsps?|teaspoons?)\b\.?""",
            RegexOption.IGNORE_CASE,
        )
        private val OPEN_BEFORE = Regex("""\s*\((?:\s*(?:about|approx(?:imately|\.)?|around|or|~|≈))*\s*$""", RegexOption.IGNORE_CASE)
        private val CLOSE_AFTER = Regex("""^\s*\)""")
        private val MUFFIN_TIN = Regex("""^[\s-]*(?:\w+\s+)?(?:muffin|cupcake|bundt|popover)""", RegexOption.IGNORE_CASE)
        private val BUTTER = Regex("""\b(?:butter|margarine)\b""", RegexOption.IGNORE_CASE)
        private val NOT_BUTTER_STICK = Regex("""^\s*(?:of\s+)?(?:cinnamon|celery|lemongrass)""", RegexOption.IGNORE_CASE)
    }
}
