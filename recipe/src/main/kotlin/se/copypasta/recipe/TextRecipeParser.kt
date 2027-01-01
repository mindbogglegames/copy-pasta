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
        parse(
            text.lines().map { raw ->
                val line = raw.trim()
                val withoutBullet = line.replace(Regex("""^[-*•·▢☐◦‣–]\s*"""), "")
                TextLine(withoutBullet, listItem = withoutBullet != line)
            }.filter { it.text.isNotEmpty() },
        )

    internal fun parse(lines: List<TextLine>): RecipeDraft? {
        val (ingredients, steps) = fromHeadings(lines) ?: fromShape(lines) ?: return null
        val firstContent = lines.indexOfFirst { it.text == ingredients.firstOrNull()?.text }
        val preamble = lines.take(firstContent.coerceAtLeast(0))
        return RecipeDraft(
            title = preamble.firstOrNull { it.text.length <= 100 && !INGREDIENTS.matches(it.text) }?.text.orEmpty(),
            servings = lines.firstNotNullOfOrNull { line -> SERVINGS.find(line.text)?.takeIf { line.text.length < 60 }?.value?.trim() }.orEmpty(),
            ingredients = ingredients,
            steps = steps,
            guessed = true,
        )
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

    private val AMOUNT_FIRST = Regex(
        """^(?:ca\.?\s*|about\s+)?(?:\d|[½⅓⅔¼¾⅛⅜⅝⅞]|(?:a|an|one|two|en|ett|två)\s+(?:cup|pinch|handful|clove|nypa|klyfta|burk|näve)\b)""",
        RegexOption.IGNORE_CASE,
    )
    private val INGREDIENTS = Regex(
        """(?:recipe\s+|the\s+)?ingredients(?:\s+list)?\s*[:.]?|ingredienser\s*:?|ingredients?\s*\(.{1,30}\)|ingredienser\s*\(.{1,30}\)|(?:du behöver|you(?:'|’)?ll need|what you need)\s*:?""",
        RegexOption.IGNORE_CASE,
    )
    private val METHOD = Regex(
        """(?:cooking\s+|recipe\s+|step[- ]by[- ]step\s+)?(?:instructions?|directions?|method|preparation|steps)\s*:?|how to (?:make|cook)(?: it| this)?\s*:?|what to do\s*:?|(?:gör\s+så\s+här|så\s+(?:här\s+)?gör\s+du(?:\s+så\s+här)?|så här gör du|tillagning|instruktion(?:er)?|tillvägagångssätt|beskrivning|metod)\s*:?""",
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
