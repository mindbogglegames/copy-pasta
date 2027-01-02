package se.copypasta.recipe

/** A line of text, with what little is known about its role on the page. */
internal data class TextLine(val text: String, val listItem: Boolean = false, val title: Boolean = false)

/**
 * Finds a recipe in plain text: pasted by the user, or taken from a page without structured data.
 * It looks for "Ingredients" and "Method" headings in English or Swedish, and without them sorts
 * lines by whether they look like an ingredient.
 */
object TextRecipeParser {

    fun parsePasted(text: String): RecipeDraft? =
        // A chat reply can hold the recipe in a code block with conversation around it.
        FENCED.findAll(text).firstNotNullOfOrNull { parse(pastedLines(it.groupValues[1])) }
            ?: parse(pastedLines(text))

    /** Chat apps copy and share text as Markdown, so its marks are read as layout and removed. */
    private fun pastedLines(text: String): List<TextLine> =
        text.lines().map { raw ->
            val trimmed = raw.trim()
            val heading = MARKDOWN_HEADING.find(trimmed)
            val line = withoutEmphasis(trimmed.drop(heading?.value?.length ?: 0))
            val withoutBullet = line.replace(BULLET, "")
            TextLine(
                text = withoutBullet.replace(LEADING_SYMBOLS, ""),
                listItem = withoutBullet != line,
                title = heading != null || (ALL_BOLD.matches(trimmed) && !looksLikeIngredient(line)),
            )
        }.filter { line -> line.text.any { it.isLetterOrDigit() } }

    private fun withoutEmphasis(text: String): String =
        text.replace(LINK, "$1")
            .replace(BOLD, "$2")
            .replace(ITALIC, "$2")
            .replace("`", "")
            .replace(ESCAPED, "$1")

    internal fun parse(lines: List<TextLine>): RecipeDraft? {
        val (ingredients, steps) = fromHeadings(lines) ?: fromShape(lines) ?: return null
        val firstContent = lines.indexOfFirst { it.text == ingredients.firstOrNull()?.text }
        val preamble = lines.take(firstContent.coerceAtLeast(0))
        return RecipeDraft(
            title = title(preamble),
            servings = lines.firstNotNullOfOrNull { line -> SERVINGS.find(line.text)?.takeIf { line.text.length < 60 }?.value?.trim() }.orEmpty(),
            totalMinutes = lines.firstNotNullOfOrNull { line -> minutes(line.text) },
            ingredients = ingredients,
            // "Want me to make it vegetarian?" is the chat, not the cooking.
            steps = steps.dropLastWhile { it.text.endsWith('?') },
            guessed = true,
        )
    }

    /** The recipe's name, rather than a chat's "Here's something with your chickpeas:" above it. */
    private fun title(preamble: List<TextLine>): String {
        val candidates = preamble.filter {
            it.text.length <= 100 && !INGREDIENTS.matches(it.text) && !SERVINGS.matches(it.text) && minutes(it.text) == null
        }
        val title = candidates.firstOrNull { it.title }
            ?: candidates.firstOrNull { it.text.last() !in ".:!?" }
            ?: candidates.firstOrNull()
        return title?.text.orEmpty()
    }

    private fun minutes(text: String): Int? {
        if (text.length >= 60) return null
        val (hours, minutes) = TIME.find(text)?.destructured ?: return null
        return ((hours.toIntOrNull() ?: 0) * 60 + (minutes.toIntOrNull() ?: 0)).takeIf { it > 0 }
    }

    private fun fromHeadings(lines: List<TextLine>): Pair<List<Line>, List<Line>>? =
        lines.indices
            .filter { INGREDIENTS.matches(lines[it].text) }
            .mapNotNull { start ->
                val method = (start + 1 until lines.size).firstOrNull { METHOD.matches(lines[it].text) } ?: return@mapNotNull null
                val end = (method + 1 until lines.size).firstOrNull { isEnd(lines[it]) } ?: lines.size
                val ingredients = section(lines.subList(start + 1, method))
                    .filter { it.text.length <= 160 && !SERVINGS.matches(it.text) }
                    .map { Line(it.text, heading = isSubheading(it)) }
                val steps = section(lines.subList(method + 1, end))
                    .map { it.copy(text = RecipeParser.stripStepNumber(it.text)) }
                    .filter { it.text.any(Char::isLetter) }
                    .map { Line(it.text, heading = isSubheading(it)) }
                (ingredients to steps).takeIf { ingredients.any { !it.heading } && steps.any { !it.heading } }
            }
            // "Ingredients" can also be a jump link at the top; the real one is followed by amounts.
            .maxByOrNull { (ingredients, _) -> ingredients.count { looksLikeIngredient(it.text) } }

    /** In a section that is mostly a list, the lines outside it are adverts and captions. */
    private fun section(lines: List<TextLine>): List<TextLine> {
        val items = lines.count { it.listItem }
        return if (items >= 3 || (items > 0 && items * 2 >= lines.size)) {
            lines.filter { it.listItem || isSubheading(it) }
        } else {
            lines
        }
    }

    private fun isSubheading(line: TextLine) =
        line.title || (line.text.endsWith(':') && line.text.length <= 50 && line.text.none { it.isDigit() })

    private fun isEnd(line: TextLine) = line.text.length <= 60 && END.containsMatchIn(line.text)

    /** Without headings: short lines that start with an amount are ingredients, what follows is steps. */
    private fun fromShape(lines: List<TextLine>): Pair<List<Line>, List<Line>>? {
        val first = lines.indexOfFirst { looksLikeIngredient(it.text) }
        if (first < 0) return null
        val last = lines.indexOfLast { looksLikeIngredient(it.text) }
        val amounts = lines.subList(first, last + 1).count { looksLikeIngredient(it.text) }
        // Scattered numbers on an ordinary page are not a recipe.
        if (amounts < 2 || amounts * 2 < last + 1 - first) return null
        var end = last + 1
        // "Salt and pepper" has no amount but belongs to the list above it.
        while (end < lines.size && lines[end].text.length <= 40 && !lines[end].text.endsWith('.')) end++
        val steps = lines.drop(end).takeWhile { !isEnd(it) }
            .map { RecipeParser.stripStepNumber(it.text) }.filter { it.isNotBlank() }
        return lines.subList(first, end).map { Line(it.text, heading = isSubheading(it)) } to steps.map { Line(it) }
    }

    private fun looksLikeIngredient(text: String) =
        text.length <= 120 && !text.contains(Regex("""^\d{1,2}[.)]\s""")) && AMOUNT_FIRST.containsMatchIn(text)

    private val FENCED = Regex("""```[^\n`]*\n(.*?)```""", RegexOption.DOT_MATCHES_ALL)
    private val MARKDOWN_HEADING = Regex("""^#{1,6}\s+""")
    private val ALL_BOLD = Regex("""(?:\*\*[^*]+\*\*|__[^_]+__)\s*:?""")
    private val BULLET = Regex("""^[-*•·▢☐◦‣–]\s*(?:\[[ xX]?\]\s*)?""")
    private val LEADING_SYMBOLS = Regex("""^[\p{So}\p{Sk}\uFE0F\u200D\s]+""")
    private val LINK = Regex("""\[([^\[\]]+)\]\([^()\s]*\)""")
    private val BOLD = Regex("""(\*\*|__)(?=\S)(.+?)(?<=\S)\1""")
    private val ITALIC = Regex("""(?<![\w*])([*_])(?=\S)(.+?)(?<=\S)\1(?![\w*])""")
    private val ESCAPED = Regex("""\\([^\w\s])""")

    private val TIME = Regex(
        """(?:^|[|·•,]\s*)(?:total\s+)?(?:time|tid)\s*:?\s*(?:ca\.?\s*|about\s+|~\s*)?(?=\d)(?:(\d{1,2})\s*(?:h|hours?|hrs?|tim(?:mar|me)?)\b)?\s*(?:(?:and|och)\s+)?(?:(\d{1,3})\s*(?:m|mins?|minutes?|minuter)\b)?""",
        RegexOption.IGNORE_CASE,
    )
    private val AMOUNT_FIRST = Regex(
        """^(?:ca\.?\s*|about\s+)?(?:\d|[½⅓⅔¼¾⅛⅜⅝⅞]|(?:a|an|one|two|en|ett|två)\s+(?:cup|pinch|handful|clove|nypa|klyfta|burk|näve)\b)""",
        RegexOption.IGNORE_CASE,
    )
    private val INGREDIENTS = Regex(
        """(?:recipe\s+|the\s+)?ingredients(?:\s+list)?\s*[:.]?|(?:ingredients?|ingredienser)\s*(?:\(.{1,30}\))?\s*:?|(?:du behöver|you(?:'|’)?ll need|what you need)\s*:?""",
        RegexOption.IGNORE_CASE,
    )
    private val METHOD = Regex(
        """(?:(?:cooking\s+|recipe\s+|step[- ]by[- ]step\s+)?(?:instructions?|directions?|method|preparation|steps)\s*:?|how to (?:make|cook)(?: it| this)?\s*:?|what to do\s*:?|(?:gör\s+så\s+här|så\s+(?:här\s+)?gör\s+du(?:\s+så\s+här)?|så här gör du|tillagning|instruktion(?:er)?|tillvägagångssätt|beskrivning|metod)\s*:?)(?:\s*\(.{1,30}\)\s*:?)?""",
        RegexOption.IGNORE_CASE,
    )
    private val END = Regex(
        """^(?:(?:recipe\s+|chef['’]?s\s+)?(?:notes?|tips?|nutrition)\b|nutrition(?:al)?|comments?\b|\d+ comments?|reviews?\b|related|more recipes|you (?:may|might) also|did you make|leave a|share this|kommentar|näringsvärde|näringsinnehåll|fler recept|relaterade|liknande recept|dela\b|betygsätt|tips!?$)""",
        RegexOption.IGNORE_CASE,
    )
    private val SERVINGS = Regex(
        """(?:(?:serves|servings|yields?|makes|portioner|antal portioner)\s*:?\s*\d[\w\s–-]{0,20}|\d+(?:\s*[-–]\s*\d+)?\s+(?:servings|portioner|personer|people)\b)""",
        RegexOption.IGNORE_CASE,
    )
}
