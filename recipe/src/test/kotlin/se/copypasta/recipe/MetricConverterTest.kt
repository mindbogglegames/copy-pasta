package se.copypasta.recipe

import org.junit.Assert.assertEquals
import org.junit.Test

class MetricConverterTest {
    private val converter = MetricConverter(bareDegreesAreFahrenheit = true)

    private fun ingredients(vararg cases: Pair<String, String>) {
        val actual = cases.joinToString("\n") { (input, _) -> "$input => ${converter.ingredient(input)}" }
        assertEquals(cases.joinToString("\n") { (input, expected) -> "$input => $expected" }, actual)
    }

    private fun steps(vararg cases: Pair<String, String>) {
        val actual = cases.joinToString("\n") { (input, _) -> "$input => ${converter.step(input)}" }
        assertEquals(cases.joinToString("\n") { (input, expected) -> "$input => $expected" }, actual)
    }

    @Test fun `cups of dry ingredients become grams`() = ingredients(
        "2 cups all-purpose flour" to "240 g all-purpose flour",
        "2 1/4 cups flour" to "270 g flour",
        "1½ cups granulated sugar" to "300 g granulated sugar",
        "1 cup packed light brown sugar" to "215 g packed light brown sugar",
        "1 packed cup brown sugar" to "215 g brown sugar",
        "1/2 cup unsalted butter, softened" to "115 g unsalted butter, softened",
        "1 and 1/2 cups powdered sugar" to "170 g powdered sugar",
        "1-1/2 cups old-fashioned oats" to "150 g old-fashioned oats",
        "¼ cup cocoa powder" to "20 g cocoa powder",
        "1 cup milk chocolate chips" to "170 g milk chocolate chips",
        "1 cup creamy peanut butter" to "270 g creamy peanut butter",
        "1 c. sugar" to "200 g sugar",
        "1 cup grated Parmesan cheese" to "100 g grated Parmesan cheese",
        "1 cup of white rice" to "200 g of white rice",
        "1 cup plus 2 tablespoons flour" to "120 g plus 2 tablespoons flour",
    )

    @Test fun `liquids and unlisted ingredients become volumes`() = ingredients(
        "1 cup whole milk" to "2.4 dl whole milk",
        "1/4 cup olive oil" to "60 ml olive oil",
        "3 cups chicken broth" to "7.2 dl chicken broth",
        "6 cups water" to "1.4 l water",
        "1 cup coconut milk" to "2.4 dl coconut milk",
        "1 cup buttermilk" to "2.4 dl buttermilk",
        "2 tablespoons sugar" to "2 tablespoons sugar",
        "1/4 cup rice vinegar" to "60 ml rice vinegar",
        "2 cups butternut squash, cubed" to "4.8 dl butternut squash, cubed",
        "1 cup sour cream" to "2.4 dl sour cream",
        "1 cup milk or melted butter" to "2.4 dl milk or melted butter",
        "2 fl oz lemon juice" to "60 ml lemon juice",
        "1 quart vegetable stock" to "9.5 dl vegetable stock",
    )

    @Test fun `pounds and ounces and sticks become grams`() = ingredients(
        "1 lb ground beef" to "450 g ground beef",
        "1 lb. ground beef" to "450 g ground beef",
        "2 pounds chicken thighs" to "910 g chicken thighs",
        "3 lbs potatoes" to "1.35 kg potatoes",
        "1 lb 8 oz beef chuck" to "680 g beef chuck",
        "8 oz. cream cheese" to "225 g cream cheese",
        "1 (14.5 oz) can diced tomatoes" to "1 (410 g) can diced tomatoes",
        "2 14-ounce cans chickpeas" to "2 400 g cans chickpeas",
        "1-2 lb salmon" to "450–910 g salmon",
        "1 stick butter" to "115 g butter",
        "1 cinnamon stick" to "1 cinnamon stick",
        "1 stick cinnamon and some butter" to "1 stick cinnamon and some butter",
        "one pound of spaghetti" to "450 g of spaghetti",
        "half a pound of bacon" to "225 g of bacon",
        "1 1/2 to 2 pounds pork shoulder" to "680–910 g pork shoulder",
    )

    @Test fun `a metric amount on the page is used as written`() = ingredients(
        "1 cup (240 ml) milk" to "240 ml milk",
        "2¼ cups (281g) all-purpose flour" to "281g all-purpose flour",
        "1 cup/240ml milk" to "240ml milk",
        "200g/7oz dark chocolate" to "200g dark chocolate",
        "225 g (8 oz) butter" to "225 g butter",
        "1 cup (2 sticks; 227 g) butter" to "227 g butter",
        "1 cup (2 sticks) butter" to "225 g butter",
        "2 cups flour (250 g)" to "250 g flour",
        "1 (14-ounce/400g) can tomatoes" to "1 (400g) can tomatoes",
        "1 cup or 240 ml milk" to "240 ml milk",
        "6 tablespoons (85g) butter" to "6 tablespoons (85g) butter",
        "2 lbs (8 oz each) steaks" to "910 g (225 g each) steaks",
        "1 cup (240 ml, warm) milk" to "240 ml (warm) milk",
    )

    @Test fun `metric and unitless text is untouched`() = ingredients(
        "3 dl vispgrädde" to "3 dl vispgrädde",
        "1 kg (1000 g) mjöl" to "1 kg (1000 g) mjöl",
        "500 g nötfärs" to "500 g nötfärs",
        "2 msk smör" to "2 msk smör",
        "1,5 dl mjölk" to "1,5 dl mjölk",
        "2 eggs" to "2 eggs",
        "Salt & pepper" to "Salt & pepper",
        "3 cloves garlic" to "3 cloves garlic",
    )

    @Test fun `oven temperatures`() = steps(
        "Preheat oven to 350°F." to "Preheat oven to 175 °C.",
        "Preheat the oven to 400 degrees F." to "Preheat the oven to 200 °C.",
        "Heat oven to 350 degrees." to "Heat oven to 175 °C.",
        "Bake at 425F for 20 minutes" to "Bake at 220 °C for 20 minutes",
        "Bake at 350ºF (175ºC) until done." to "Bake at 175°C until done.",
        "Heat the oven to 180C/350F/gas 4." to "Heat the oven to 180C/gas 4.",
        "Heat to 350°F to 375°F" to "Heat to 175 °C to 190 °C",
        "Fry at 350-375°F" to "Fry at 175–190 °C",
        "Cook to an internal temperature of 165 degrees Fahrenheit." to "Cook to an internal temperature of 74 °C.",
        "Sätt ugnen på 200 grader." to "Sätt ugnen på 200 grader.",
        "Rotate the pan 180 degrees halfway." to "Rotate the pan 180 degrees halfway.",
        "Heat the oven to 180 degrees C." to "Heat the oven to 180 degrees C.",
    )

    @Test fun `sizes and amounts inside steps`() = steps(
        "Grease a 9x13-inch pan." to "Grease a 23x33 cm pan.",
        "Use a 9 x 5 inch tin." to "Use a 23x13 cm tin.",
        "Use a 9x13-inch (23x33 cm) pan." to "Use a 23x33 cm pan.",
        "Line an 8-inch square pan." to "Line an 20 cm square pan.",
        "Cut into 1-inch cubes" to "Cut into 2.5 cm cubes",
        "Roll 1/4-inch thick" to "Roll 6 mm thick",
        "Roll out 1/4- to 1/2-inch thick" to "Roll out 0.6–1.3 cm thick",
        "Fill a 12-cup muffin tin." to "Fill a 12-cup muffin tin.",
        "Stir in 1 cup of the flour." to "Stir in 120 g of the flour.",
        "Add 2 cups water and the flour." to "Add 4.8 dl water and the flour.",
        "Add 8 oz. Stir well." to "Add 225 g. Stir well.",
        "Put all 3 in the bowl." to "Put all 3 in the bowl.",
        "Simmer 10 to 15 minutes." to "Simmer 10 to 15 minutes.",
        "Scoop ¼ cup of batter" to "Scoop 60 ml of batter",
    )

    @Test fun `bare degrees are left alone in metric recipes`() {
        assertEquals("Bake at 200 degrees.", MetricConverter().step("Bake at 200 degrees."))
        assertEquals("Bake at 175 °C.", MetricConverter().step("Bake at 350 degrees."))
    }
}
