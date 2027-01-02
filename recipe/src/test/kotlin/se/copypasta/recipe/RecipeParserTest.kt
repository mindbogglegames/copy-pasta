package se.copypasta.recipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeParserTest {
    private val url = "https://example.com/recipe"

    private fun parse(html: String) = RecipeParser.parsePage(html, url)!!
    private fun jsonLd(json: String) =
        parse("""<html><head><title>x</title><script type="application/ld+json">$json</script></head><body></body></html>""")

    private fun RecipeDraft.ingredientTexts() = ingredients.map { it.text }
    private fun RecipeDraft.stepTexts() = steps.map { it.text }

    @Test fun `reads a recipe from a graph with typed steps`() {
        val recipe = jsonLd(
            """{"@context":"https://schema.org","@graph":[{"@type":"WebPage","name":"Blog"},
            {"@type":["Recipe","NewsArticle"],"name":"Mac &amp; Cheese","recipeYield":["4","4 servings"],
            "prepTime":"PT15M","cookTime":"PT1H","totalTime":"PT1H15M",
            "image":[{"@type":"ImageObject","url":"https://example.com/a.jpg"}],
            "recipeIngredient":["1 lb macaroni","2 cups  milk","1&#x2F;2 cup butter"],
            "recipeInstructions":[{"@type":"HowToStep","text":"Boil the pasta."},
              {"@type":"HowToStep","name":"Mix","text":"<p>Bake at 350&deg;F.</p>"}]}]}""",
        )
        assertEquals("Mac & Cheese", recipe.title)
        assertEquals("4 servings", recipe.servings)
        assertEquals(75, recipe.totalMinutes)
        assertEquals("https://example.com/a.jpg", recipe.imageUrl)
        assertEquals(listOf("1 lb macaroni", "2 cups milk", "1/2 cup butter"), recipe.ingredientTexts())
        assertEquals(listOf("Boil the pasta.", "Bake at 350°F."), recipe.stepTexts())
        assertEquals(url, recipe.sourceUrl)
        assertFalse(recipe.guessed)
    }

    @Test fun `finds the photo however the site gives it`() {
        fun image(json: String, head: String = "") = parse(
            """$head<script type="application/ld+json">{"@type":"Recipe","name":"X","recipeIngredient":["1 egg"],
            "recipeInstructions":["Boil."],"image":$json}</script>""",
        ).imageUrl
        val og = """<meta property="og:image" content="/og.jpg">"""

        assertEquals("https://example.com/a.jpg", image(""""/a.jpg""""))
        assertEquals("https://cdn.example.com/a.jpg", image("""["//cdn.example.com/a.jpg","b.jpg"]"""))
        assertEquals("https://example.com/og.jpg", image("""{"@id":"#photo"}""", og))
        assertNull(image("[]"))
    }

    @Test fun `keeps section names as headings`() {
        val recipe = jsonLd(
            """[{"@type":"Recipe","name":"Cake","recipeIngredient":["2 eggs"],"recipeInstructions":[
            {"@type":"HowToSection","name":"Frosting","itemListElement":[{"@type":"HowToStep","text":"Whip."}]}]}]""",
        )
        assertEquals(listOf(Line("Frosting", heading = true), Line("Whip.")), recipe.steps)
    }

    @Test fun `splits instructions given as one block`() {
        fun steps(instructions: String) =
            jsonLd("""{"@type":"Recipe","name":"X","recipeIngredient":["1 egg"],"recipeInstructions":$instructions}""").stepTexts()

        val expected = listOf("Mix.", "Bake for 10 minutes.")
        assertEquals(expected, steps(""""1. Mix.\n2. Bake for 10 minutes.""""))
        assertEquals(expected, steps(""""<ol><li>Mix.</li><li>Bake for 10 minutes.</li></ol>""""))
        assertEquals(expected, steps(""""&lt;p&gt;Mix.&lt;/p&gt;&lt;p&gt;Bake for 10 minutes.&lt;/p&gt;""""))
        assertEquals(expected, steps("""["Step 1: Mix.", "Step 2: Bake for 10 minutes."]"""))
        assertEquals(expected, steps("""{"@type":"ItemList","itemListElement":[{"@type":"ListItem","item":{"@type":"HowToStep","text":"Mix."}},{"@type":"HowToStep","text":"Bake for 10 minutes."}]}"""))
    }

    @Test fun `survives raw line breaks inside JSON strings`() {
        val recipe = jsonLd("{\"@type\":\"Recipe\",\"name\":\"Pann\nkakor\",\"recipeIngredient\":[\"3 ägg\"],\"recipeInstructions\":\"Vispa.\tStek.\"}")
        assertEquals("Pann kakor", recipe.title)
        assertEquals(listOf("3 ägg"), recipe.ingredientTexts())
    }

    @Test fun `skips broken JSON and reads microdata`() {
        val recipe = parse(
            """<script type="application/ld+json">{"@type":"Recipe",,,</script>
            <div itemscope itemtype="http://schema.org/Recipe"><h1 itemprop="name">Våfflor</h1>
            <span itemprop="recipeYield">4 portioner</span><meta itemprop="totalTime" content="PT30M">
            <li itemprop="recipeIngredient">3 dl mjöl</li><li itemprop="recipeIngredient">4 dl mjölk</li>
            <div itemprop="recipeInstructions"><ol><li>Vispa ihop.</li><li>Grädda.</li></ol></div></div>""",
        )
        assertEquals("Våfflor", recipe.title)
        assertEquals("4 portioner", recipe.servings)
        assertEquals(30, recipe.totalMinutes)
        assertEquals(listOf("3 dl mjöl", "4 dl mjölk"), recipe.ingredientTexts())
        assertEquals(listOf("Vispa ihop.", "Grädda."), recipe.stepTexts())
    }

    @Test fun `guesses from headings when there is no structured data`() {
        val recipe = parse(
            """<title>Site</title><nav><ul><li>Home</li></ul></nav><h1>Lasagne</h1><p>A long story. <a>Ingredients</a></p>
            <h2>Ingredients</h2><h3>Sauce</h3><ul><li>1 lb beef</li><li><b>2</b> onions</li><li>salt</li></ul><p>Advert</p>
            <h2>Instructions</h2><ol><li>Fry the beef.</li><li>Layer it.</li><li>Bake.</li></ol>
            <h2>Comments</h2><ul><li>Nice!</li></ul>""",
        )
        assertEquals("Lasagne", recipe.title)
        assertEquals(listOf("Sauce", "1 lb beef", "2 onions", "salt"), recipe.ingredientTexts())
        assertTrue(recipe.ingredients.first().heading)
        assertEquals(listOf("Fry the beef.", "Layer it.", "Bake."), recipe.stepTexts())
        assertTrue(recipe.guessed)
    }

    @Test fun `fills missing steps from the page text`() {
        val recipe = parse(
            """<script type="application/ld+json">{"@type":"Recipe","name":"Soppa","recipeIngredient":["1 lök"]}</script>
            <h2>Ingredienser</h2><ul><li>1 lök</li></ul><h2>Gör så här</h2><p>Hacka löken.</p><p>Koka.</p><h2>Näringsvärde</h2><p>100 kcal</p>""",
        )
        assertEquals("Soppa", recipe.title)
        assertEquals(listOf("1 lök"), recipe.ingredientTexts())
        assertEquals(listOf("Hacka löken.", "Koka."), recipe.stepTexts())
        assertTrue(recipe.guessed)
    }

    @Test fun `an ordinary page is not a recipe`() {
        assertNull(RecipeParser.parsePage("<h1>News</h1><p>3 people met.</p><p>It was nice and they talked for long.</p>", url))
    }

    @Test fun `reads pasted text with headings`() {
        val recipe = TextRecipeParser.parsePasted(
            """
            Pannkakor
            4 portioner

            Ingredienser:
            • 3 dl mjöl
            • 6 dl mjölk
            • 3 ägg

            Gör så här:
            1. Vispa ihop mjöl och mjölk.
            2. Stek i smör.
            """.trimIndent(),
        )!!
        assertEquals("Pannkakor", recipe.title)
        assertEquals("4 portioner", recipe.servings)
        assertEquals(listOf("3 dl mjöl", "6 dl mjölk", "3 ägg"), recipe.ingredientTexts())
        assertEquals(listOf("Vispa ihop mjöl och mjölk.", "Stek i smör."), recipe.stepTexts())
    }

    @Test fun `reads pasted text without headings`() {
        val recipe = TextRecipeParser.parsePasted(
            "Scones\n2 cups flour\n1/2 cup butter\nPinch of salt\nRub the butter into the flour and salt.\nBake at 425F for 12 minutes.",
        )!!
        assertEquals("Scones", recipe.title)
        assertEquals(listOf("2 cups flour", "1/2 cup butter", "Pinch of salt"), recipe.ingredientTexts())
        assertEquals(listOf("Rub the butter into the flour and salt.", "Bake at 425F for 12 minutes."), recipe.stepTexts())
    }

    private val fromClaude = """
        Chickpea and spinach curry
        Serves: 2
        Time: 1 h 10 min

        Ingredients
        - 400 g chickpeas, drained
        - 1 tbsp oil
        For the rice:
        - 2 dl basmati rice
        - Salt

        Method
        1. Fry the onion in the oil for 5 minutes.
        2. Add the chickpeas.
        3. Serve with the rice.
    """.trimIndent()

    private fun checkCurry(recipe: RecipeDraft) {
        assertEquals("Chickpea and spinach curry", recipe.title)
        assertEquals(2.0, Servings.parse(recipe.servings)!!.count, 0.0)
        assertEquals(70, recipe.totalMinutes)
        assertEquals(
            listOf("400 g chickpeas, drained", "1 tbsp oil", "For the rice:", "2 dl basmati rice", "Salt"),
            recipe.ingredientTexts(),
        )
        assertTrue(recipe.ingredients[2].heading)
        assertEquals(
            listOf("Fry the onion in the oil for 5 minutes.", "Add the chickpeas.", "Serve with the rice."),
            recipe.stepTexts(),
        )
    }

    // The format that the README asks Claude for.
    @Test fun `reads a recipe in the format Claude is asked for`() {
        checkCurry(TextRecipeParser.parsePasted(fromClaude)!!)
        // Selecting text on a phone can lose the bullets and numbers.
        checkCurry(TextRecipeParser.parsePasted(fromClaude.replace(Regex("(?m)^(?:- |\\d\\. )"), ""))!!)
    }

    @Test fun `reads only the code block of a whole chat reply`() {
        checkCurry(
            TextRecipeParser.parsePasted(
                "Here's one that uses up 2 things:\n- 1 onion\n- 2 carrots\n\n```text\n$fromClaude\n```\n\nWant a side dish too?",
            )!!,
        )
    }

    @Test fun `reads an ordinary Claude reply in Markdown`() {
        val recipe = TextRecipeParser.parsePasted(
            """
            Here's a quick dinner with what you have!

            ## 🍛 Chickpea and spinach curry

            **Serves:** 2 | **Time:** 1 h 10 min

            ### 🥕 Ingredients (for 2)
            - **400 g** chickpeas, drained
            * 1 tbsp *oil*

            **For the rice:**
            - [ ] 2 dl [basmati rice](https://example.com/rice)
            - Salt

            ---

            ### Method (about 1 hour):
            1. Fry the onion in the **oil** for 5 minutes.
            2. Add the chickpeas.
            3\. Serve with the rice.

            Want me to make it spicier?
            """.trimIndent(),
        )!!
        checkCurry(recipe)
    }

    @Test fun `bold subheadings and bold steps are told apart from amounts`() {
        val recipe = TextRecipeParser.parsePasted(
            "**Omelette**\n**Ingredients**\n**3 eggs**\n**Filling**\n1 dl cheese\n**Instructions**\n1. **Whisk** the eggs.\n2. **Fry.** Use 2 * 3 drops_of_oil.\n**Tip:** Add ham.",
        )!!
        assertEquals("Omelette", recipe.title)
        assertEquals(listOf("3 eggs", "Filling", "1 dl cheese"), recipe.ingredientTexts())
        assertEquals(listOf(false, true, false), recipe.ingredients.map { it.heading })
        assertEquals(listOf("Whisk the eggs.", "Fry. Use 2 * 3 drops_of_oil."), recipe.stepTexts())
    }

    @Test fun `conversion keeps the original wording`() {
        val recipe = TextRecipeParser.parsePasted("Ingredients\n1 cup milk\n2 cups flour\n2 eggs\nMethod\nBake at 250 degrees.")!!.toMetric()
        assertEquals(Line("2.4 dl milk", "1 cup milk"), recipe.ingredients[0])
        assertFalse(recipe.ingredients[2].converted)
        assertEquals("Bake at 120 °C.", recipe.steps.single().text)
    }
}
