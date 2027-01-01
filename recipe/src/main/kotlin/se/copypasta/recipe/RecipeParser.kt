package se.copypasta.recipe

import java.net.URL
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * Reads a recipe from a web page. It tries the structured data that recipe sites embed for search
 * engines first, and falls back to guessing from the visible text.
 *
 * The result is in the page's own units; call [toMetric] on it.
 */
object RecipeParser {

    /** Returns null when nothing on the page looks like a recipe. */
    fun parsePage(html: String, url: String): RecipeDraft? = parsePage(Jsoup.parse(html, url), url)

    fun parsePage(page: Document, url: String): RecipeDraft? {
        val structured = fromJsonLd(page) ?: fromMicrodata(page)
        val complete = structured?.takeIf { it.ingredients.isNotEmpty() && it.steps.isNotEmpty() }
        val found = complete ?: merge(structured, TextRecipeParser.parse(pageLines(page)))
        return found?.copy(
            title = found.title.ifBlank { pageTitle(page) },
            sourceUrl = url,
            imageUrl = absolute(found.imageUrl, url)
                ?: absolute(page.selectFirst("meta[property=og:image]")?.attr("content"), url),
        )
    }

    /** Some sites publish only half of a recipe as structured data; fill the rest from the text. */
    private fun merge(structured: RecipeDraft?, guess: RecipeDraft?): RecipeDraft? {
        if (structured == null) return guess?.copy(title = "") // The page title beats a guessed one.
        if (guess == null) return structured.takeIf { it.ingredients.isNotEmpty() || it.steps.isNotEmpty() }
        return structured.copy(
            ingredients = structured.ingredients.ifEmpty { guess.ingredients },
            steps = structured.steps.ifEmpty { guess.steps },
            guessed = true,
        )
    }

    // --- JSON-LD ---

    private val json = Json { isLenient = true; allowTrailingComma = true; allowComments = true }

    private fun fromJsonLd(page: Document): RecipeDraft? =
        page.select("script[type*=ld+json]")
            .mapNotNull { script -> parseJson(script.data()) }
            .flatMap { root -> findRecipes(root) }
            .map { toDraft(it) }
            // A page can also carry cut-down recipes, such as teasers for related ones.
            .maxByOrNull { (if (it.ingredients.isNotEmpty()) 1 else 0) + (if (it.steps.isNotEmpty()) 1 else 0) }

    private fun parseJson(data: String): JsonElement? {
        val text = data.trim()
            .removePrefix("<!--").removeSuffix("-->")
            .removePrefix("//<![CDATA[").removeSuffix("//]]>")
            .trim().trimEnd(';')
        if (text.isEmpty()) return null
        return runCatching { json.parseToJsonElement(text) }.getOrNull()
            // Raw line breaks and tabs inside strings are invalid JSON, but common.
            ?: runCatching { json.parseToJsonElement(text.replace(Regex("[\\u0000-\\u001F]"), " ")) }.getOrNull()
    }

    private fun findRecipes(element: JsonElement): List<JsonObject> = when (element) {
        is JsonArray -> element.flatMap { findRecipes(it) }
        is JsonObject ->
            if (types(element).any { it.substringAfterLast('/').equals("Recipe", ignoreCase = true) }) listOf(element)
            else element.values.flatMap { findRecipes(it) }
        else -> emptyList()
    }

    private fun types(element: JsonObject): List<String> = strings(element["@type"])

    private fun toDraft(recipe: JsonObject): RecipeDraft = RecipeDraft(
        title = plain(strings(recipe["name"]).firstOrNull().orEmpty()),
        servings = servings(strings(recipe["recipeYield"] ?: recipe["yield"])),
        totalMinutes = minutes(strings(recipe["totalTime"]).firstOrNull())
            ?: listOfNotNull(
                minutes(strings(recipe["prepTime"]).firstOrNull()),
                minutes(strings(recipe["cookTime"]).firstOrNull()),
            ).sum().takeIf { it > 0 },
        ingredients = ingredientLines(recipe["recipeIngredient"] ?: recipe["ingredients"]),
        steps = tidySteps(instructionLines(recipe["recipeInstructions"])),
        imageUrl = image(recipe["image"]),
    )

    private fun ingredientLines(element: JsonElement?): List<Line> =
        strings(element)
            .flatMap { if (element is JsonPrimitive) splitBlocks(it) else listOf(plain(it)) }
            .filter { it.isNotBlank() }
            .map { Line(it) }

    private fun instructionLines(element: JsonElement?): List<Line> = when (element) {
        null -> emptyList()
        is JsonPrimitive -> splitBlocks(element.contentOrNull.orEmpty()).map { Line(it) }
        is JsonArray -> element.flatMap { instructionLines(it) }
        is JsonObject -> {
            val children = element["itemListElement"] ?: element["steps"] ?: element["step"]
            val name = plain(strings(element["name"]).firstOrNull().orEmpty())
            val text = strings(element["text"]).firstOrNull() ?: strings(element["description"]).firstOrNull()
            when {
                types(element).any { it.endsWith("HowToSection") } -> {
                    val lines = instructionLines(children)
                    if (name.isBlank() || lines.isEmpty()) lines else listOf(Line(name, heading = true)) + lines
                }
                // A HowToStep's own text is complete; its itemListElement only repeats it in parts.
                !text.isNullOrBlank() -> splitBlocks(text).map { Line(it) }
                children != null -> instructionLines(children)
                element["item"] != null -> instructionLines(element["item"])
                name.isNotBlank() -> listOf(Line(name))
                else -> emptyList()
            }
        }
    }

    private fun image(element: JsonElement?): String? = when (element) {
        is JsonPrimitive -> element.contentOrNull
        is JsonArray -> element.firstNotNullOfOrNull { image(it) }
        is JsonObject -> image(element["url"] ?: element["contentUrl"])
        else -> null
    }?.takeIf { it.isNotBlank() }

    /** Sites also give image addresses as "/images/a.jpg" or "//cdn.example.com/a.jpg". */
    @Suppress("DEPRECATION") // URI, the suggested replacement, rejects addresses with spaces in them.
    private fun absolute(address: String?, page: String): String? =
        address?.trim()?.ifBlank { null }
            ?.let { runCatching { URL(URL(page), it).toString() }.getOrNull() }
            ?.takeIf { it.startsWith("http") }

    private fun strings(element: JsonElement?): List<String> = when (element) {
        is JsonPrimitive -> listOfNotNull(element.contentOrNull)
        is JsonArray -> element.flatMap { strings(it) }
        is JsonObject -> strings(element["@value"] ?: element["name"] ?: element["text"])
        else -> emptyList()
    }

    // --- Microdata ---

    private fun fromMicrodata(page: Document): RecipeDraft? {
        val recipe = page.selectFirst("[itemtype*=schema.org/Recipe]") ?: return null
        fun props(name: String) = recipe.select("[itemprop~=(?i)(^|\\s)$name(\\s|$)]")
        fun Element.value() = attr("content").ifBlank { attr("datetime") }.ifBlank { text() }

        val ingredients = (props("recipeIngredient") + props("ingredients"))
            .map { plain(it.value()) }.filter { it.isNotBlank() }
        val instructions = props("recipeInstructions").flatMap { element ->
            val items = element.select("[itemprop=text], li").filter { it.select("li").size <= 1 }
            if (items.isNotEmpty()) items.map { plain(it.text()) } else splitBlocks(element.html())
        }
        return RecipeDraft(
            title = plain(props("name").firstOrNull()?.value().orEmpty()),
            servings = servings(props("recipeYield").map { it.value() }),
            totalMinutes = minutes(props("totalTime").firstOrNull()?.value()),
            ingredients = ingredients.map { Line(it) },
            steps = tidySteps(instructions.distinct().map { Line(it) }),
        )
    }

    // --- Shared clean-up ---

    /** Text without markup or entities. Some sites escape entities twice. */
    private fun plain(text: String): String =
        if ('<' in text || '&' in text) squash(Jsoup.parse(Jsoup.parse(text).text()).text()) else squash(text)

    private fun squash(text: String) = text.replace(Regex("[\\s\u00A0]+"), " ").trim()

    /** Splits a block of HTML or plain text into its paragraphs, list items or lines. */
    private fun splitBlocks(text: String): List<String> {
        val decoded = if ("&lt;" in text) Jsoup.parse(text).wholeText() else text
        val lines = if (Regex("<\\w").containsMatchIn(decoded)) {
            Jsoup.parse(decoded).let { page -> pageLines(page).map { it.text } }
        } else {
            decoded.split('\n', '\r').map { plain(it) }
        }
        return lines.filter { it.isNotBlank() }
    }

    private fun tidySteps(lines: List<Line>): List<Line> =
        lines.map { it.copy(text = stripStepNumber(it.text), original = stripStepNumber(it.original)) }
            .filter { it.text.isNotBlank() }

    // Android reads ":]" inside a character class as the end of a POSIX class, so keep the colon
    // away from the bracket. The desktop JVM accepts it, so unit tests don't catch this.
    internal fun stripStepNumber(text: String): String =
        text.replace(Regex("""^(?:(?:step|steg)\s*\d{1,2}\s*[:.)-]?\s+|\d{1,2}\s*[.:)]\s+(?=\D))""", RegexOption.IGNORE_CASE), "").trim()

    /** Picks "4 servings" over "4" when a site gives both. */
    private fun servings(values: List<String>): String {
        val cleaned = values.map { plain(it) }.filter { it.isNotBlank() && it != "0" }
        return cleaned.firstOrNull { text -> text.any { it.isLetter() } } ?: cleaned.firstOrNull().orEmpty()
    }

    private fun minutes(duration: String?): Int? {
        val match = Regex("""P(?:(\d+)D)?(?:T(?:(\d+)H)?(?:([\d.]+)M)?(?:[\d.]+S)?)?""", RegexOption.IGNORE_CASE)
            .matchEntire(duration?.trim().orEmpty()) ?: return null
        val (days, hours, mins) = match.destructured
        val total = (days.toIntOrNull() ?: 0) * 24 * 60 + (hours.toIntOrNull() ?: 0) * 60 + (mins.toDoubleOrNull() ?: 0.0).toInt()
        return total.takeIf { it > 0 }
    }

    private fun pageTitle(page: Document): String {
        val heading = page.selectFirst("h1")?.text()
        val meta = page.selectFirst("meta[property=og:title]")?.attr("content")
        return listOf(heading, meta, page.title()).firstOrNull { !it.isNullOrBlank() }?.let { plain(it) }.orEmpty()
    }

    // --- Page to lines ---

    private const val BLOCKS =
        "address, article, aside, blockquote, br, dd, div, dl, dt, figure, h1, h2, h3, h4, h5, h6, hr, li, main, ol, p, section, table, td, tr, ul"

    /** The visible text, one line per block, without menus and other page furniture. */
    private fun pageLines(page: Document): List<TextLine> {
        val body = page.body().clone()
        body.select("script, style, noscript, nav, header, footer, aside, form, button, iframe, svg, [aria-hidden=true], [hidden]").remove()
        body.select("li").forEach { it.prependText(BULLET) }
        body.select("h1, h2, h3, h4, h5, h6").forEach { it.prependText(TITLE) }
        body.select(BLOCKS).forEach {
            it.before("\n")
            it.after("\n")
        }
        return body.wholeText().split('\n').map { raw ->
            TextLine(
                text = squash(raw.replace(BULLET, "").replace(TITLE, "")),
                listItem = BULLET in raw,
                title = TITLE in raw,
            )
        }.filter { it.text.isNotEmpty() }
    }

    private const val BULLET = "\uE000"
    private const val TITLE = "\uE001"
}
