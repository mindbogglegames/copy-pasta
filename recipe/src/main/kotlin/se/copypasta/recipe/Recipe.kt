package se.copypasta.recipe

import kotlinx.serialization.Serializable

/**
 * One ingredient or one step. [original] is the wording from the web page, before metric
 * conversion, so the reader can always check a converted amount.
 */
@Serializable
data class Line(
    val text: String,
    val original: String = text,
    val heading: Boolean = false,
) {
    val converted: Boolean get() = text != original
}

/** A recipe as read from a page or pasted text, before the user has reviewed and saved it. */
@Serializable
data class RecipeDraft(
    val title: String = "",
    val servings: String = "",
    val totalMinutes: Int? = null,
    val ingredients: List<Line> = emptyList(),
    val steps: List<Line> = emptyList(),
    val sourceUrl: String? = null,
    val imageUrl: String? = null,
    /** True when the page had no structured recipe data, so the content is a best guess. */
    val guessed: Boolean = false,
)

/** Returns this draft with every ingredient and step converted to metric. */
fun RecipeDraft.toMetric(): RecipeDraft {
    val everything = (ingredients + steps).map { it.original }
    val converter = MetricConverter(
        bareDegreesAreFahrenheit = MetricConverter.looksAmerican(everything),
    )
    return copy(
        ingredients = ingredients.map { it.copy(text = if (it.heading) it.original else converter.ingredient(it.original)) },
        steps = steps.map { it.copy(text = if (it.heading) it.original else converter.step(it.original)) },
    )
}
