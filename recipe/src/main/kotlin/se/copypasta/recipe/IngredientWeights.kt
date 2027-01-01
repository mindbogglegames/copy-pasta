package se.copypasta.recipe

/**
 * Grams per US cup for ingredients that are normally weighed. Anything not listed, including
 * every liquid, is converted by volume instead.
 *
 * Mostly from King Arthur Baking's ingredient weight chart
 * (https://www.kingarthurbaking.com/learn/ingredient-weight-chart); oats and the few that it
 * does not list are typical values.
 */
internal object IngredientWeights {

    /** Null weight means "looks like a listed ingredient but is not one", so use volume. */
    private class Entry(pattern: String, val gramsPerCup: Double?) {
        val regex = Regex("\\b(?:$pattern)\\b", RegexOption.IGNORE_CASE)
    }

    private fun weigh(pattern: String, grams: Int) = Entry(pattern, grams.toDouble())
    private fun volume(pattern: String) = Entry(pattern, null)

    // When two entries match at the same place in the text, the one listed first wins.
    private val entries = listOf(
        volume("""(?:\w+[ -])?(?:milk|buttermilk|cream|half[- ]and[- ]half|water|stock|broth|juice|wine|vinegar|oil|syrup|honey|molasses|sauce|extract|liqueur|beer|coffee|espresso|yogh?urt|ketchup|mayonnaise|mayo|mustard|salsa|pesto|dressing)(?! (?:cheese|chips|powder|crackers|chocolate))"""),
        volume("""cooked \w+(?: \w+)?|butter ?beans?|butter lettuce|butternut(?: squash)?|sugar snap(?: peas)?|rice noodles?|rice krispies|flour tortillas?|chocolate (?:milk|ice cream)|oat cereal"""),

        weigh("""almond (?:flour|meal)|ground almonds""", 96),
        weigh("""coconut flour""", 128),
        weigh("""rice flour""", 142),
        weigh("""semolina(?: flour)?""", 163),
        weigh("""rye flour""", 106),
        weigh("""(?:whole[- ]?wheat|wholemeal|whole[- ]?grain)(?: \w+)? flour""", 113),
        weigh("""(?:\w+[- ])?flour""", 120),
        weigh("""corn ?starch|corn ?flour""", 112),
        weigh("""corn ?meal|polenta""", 138),

        weigh("""coconut sugar""", 154),
        weigh("""(?:powdered|confectioners?['’]?s?['’]?|icing) sugar""", 113),
        weigh("""(?:(?:light|dark|golden|soft)(?:,? (?:or|light|dark))* )?(?:brown|muscovado|demerara) sugar""", 213),
        weigh("""(?:(?:granulated|white|caster|castor|cane|superfine) )?sugar""", 198),

        weigh("""(?:peanut|almond|cashew|nut|hazelnut) butter""", 270),
        weigh("""tahini""", 256),
        weigh("""(?:vegetable )?shortening""", 184),
        weigh("""butter|margarine""", 226),

        weigh("""cream cheese|ricotta|mascarpone""", 227),
        weigh("""feta|goat cheese|blue cheese""", 114),
        weigh("""(?:(?:finely |freshly )?(?:grated|shredded|shaved) )?parmesan|parmigiano(?:[- ]reggiano)?|pecorino(?: romano)?""", 100),
        weigh("""cheddar|mozzarella|gruy[eè]re|swiss cheese|monterey jack|jack cheese|gouda|(?:shredded|grated|mexican)(?: \w+){0,2} cheese""", 113),

        weigh("""(?:rolled|old[- ]fashioned|quick(?:[- ]cooking)?|porridge)? ?oats|oatmeal""", 100),
        weigh("""(?:unsweetened |dutch[- ]process(?:ed)? )?cocoa(?: powder)?""", 84),
        weigh("""chocolate(?: (?:chips|chunks|morsels))?|(?:chocolate|butterscotch|white) chips""", 170),
        weigh("""panko(?: bread ?crumbs)?""", 50),
        weigh("""(?:dry |dried )?bread ?crumbs""", 112),
        weigh("""graham cracker crumbs""", 100),

        weigh("""walnuts?""", 113),
        weigh("""pecans?""", 105),
        weigh("""(?:sliced|slivered|flaked) almonds""", 86),
        weigh("""almonds|hazelnuts|peanuts|pine nuts""", 142),
        weigh("""cashews?""", 113),
        weigh("""pistachios?""", 120),
        weigh("""sesame seeds?|sunflower seeds?|flax ?seeds?""", 140),
        weigh("""pumpkin seeds?|pepitas""", 160),
        weigh("""chia(?: seeds?)?""", 148),

        weigh("""raisins|sultanas|currants|chopped dates|dates""", 149),
        weigh("""dried cranberries|dried cherries""", 114),
        weigh("""(?:sweetened )?(?:shredded|flaked|desiccated)(?: (?:sweetened|unsweetened))? coconut|coconut flakes""", 75),
        weigh("""blueberries""", 150),
        weigh("""raspberries""", 120),
        weigh("""(?:sliced )?strawberries""", 167),

        weigh("""rice""", 198),
        weigh("""quinoa""", 177),
        weigh("""lentils|split peas""", 195),
        weigh("""couscous|bulgur""", 175),
        weigh("""pumpkin pur[eé]e|canned pumpkin|mashed banana""", 227),
    )

    /** Grams per cup of the ingredient named first in [name], or null to convert by volume. */
    fun gramsPerCup(name: String): Double? =
        entries
            .mapNotNull { entry -> entry.regex.find(name)?.let { it.range.first to entry } }
            // minBy keeps the first of equals, which is what gives the list its priority order.
            .minByOrNull { it.first }
            ?.second
            ?.gramsPerCup
}
