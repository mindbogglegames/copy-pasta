package se.copypasta.recipe

import se.copypasta.recipe.Numbers.NUMBER

/** How much a recipe makes, such as 4 "servings" or 12 "cookies". */
data class Servings(val count: Double, val label: String) {

    companion object {
        private val COUNT = Regex("""(?<![\d.,/])($NUMBER)(?:\s*(?:-|–|—|to|till)\s*$NUMBER)?""", RegexOption.IGNORE_CASE)
        private val SIZE = Regex("""^[\s-]*(?:cm|mm|inch|in\b|"|x\s*\d|%|g\b|kg\b|ml\b|dl\b|l\b)""", RegexOption.IGNORE_CASE)

        /** Returns null when [text] gives no number, as in "one big cake" or "a 23 cm cake". */
        fun parse(text: String): Servings? {
            val clean = Numbers.normalise(text)
            val match = COUNT.find(clean) ?: return null
            val after = clean.substring(match.range.last + 1)
            val count = Numbers.parseNumber(match.groupValues[1])?.takeIf { it > 0 } ?: return null
            if (SIZE.containsMatchIn(after)) return null
            val label = after.split('(', ',', ';', '.').first().trim().trim('-', ':').trim()
            return Servings(count, label.takeIf { it.length in 1..24 } ?: "servings")
        }
    }
}
