package se.copypasta.recipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScalingTest {
    private fun scaled(factor: Double, vararg cases: Pair<String, String>) {
        val actual = cases.joinToString("\n") { (input, _) -> "$input => ${IngredientScaler.scale(input, factor)}" }
        assertEquals(cases.joinToString("\n") { (input, expected) -> "$input => $expected" }, actual)
    }

    @Test fun `doubles amounts`() = scaled(
        2.0,
        "240 g all-purpose flour" to "480 g all-purpose flour",
        "281g flour" to "560g flour",
        "600 g potatis" to "1.2 kg potatis",
        "2.4 dl milk" to "4.8 dl milk",
        "1,5 dl mjölk" to "3 dl mjölk",
        "2 eggs" to "4 eggs",
        "1/2 tsp salt" to "1 tsp salt",
        "1 ½ msk olja" to "3 msk olja",
        "1–2 cloves garlic" to "2–4 cloves garlic",
        "ca 2 dl vatten" to "ca 4 dl vatten",
        "en halv citron" to "1 citron",
        "Juice of 1 lemon" to "Juice of 2 lemon",
        "Saften av 1 lime" to "Saften av 2 lime",
        "2 eggs plus 1 egg yolk" to "4 eggs plus 2 egg yolk",
        "120 g plus 2 tablespoons flour" to "240 g plus 4 tablespoons flour",
        "6 tablespoons (85g) butter" to "12 tablespoons (170g) butter",
        "2 carrots (200 g)" to "4 carrots (400 g)",
        "Flour, 200 g" to "Flour, 400 g",
    )

    @Test fun `halves amounts`() = scaled(
        0.5,
        "3 eggs" to "1 ½ eggs",
        "1 egg" to "½ egg",
        "1 dl grädde" to "½ dl grädde",
        "2.4 dl milk" to "1.2 dl milk",
        "1 kg potatoes" to "500 g potatoes",
        "1.35 kg potatoes" to "680 g potatoes",
        "1 l vatten" to "5 dl vatten",
        "115 g butter" to "60 g butter",
        "1/4 tsp pepper" to "⅛ tsp pepper",
        "5 g salt" to "2.5 g salt",
    )

    @Test fun `awkward factors give amounts that can be measured`() = scaled(
        6 / 4.0,
        "1 egg" to "1 ½ egg",
        "1 tsp salt" to "1 ½ tsp salt",
        "2.4 dl milk" to "3.6 dl milk",
        "57 g butter" to "85 g butter",
        "1/3 cup oil" to "½ cup oil",
    )

    @Test fun `numbers that are not amounts stay`() = scaled(
        2.0,
        "1 (410 g) can tomatoes" to "2 (410 g) can tomatoes",
        "2 400 g cans chickpeas" to "4 400 g cans chickpeas",
        "1 burk krossade tomater (400 g)" to "2 burk krossade tomater (400 g)",
        "2 x 400 g kikärtor" to "4 x 400 g kikärtor",
        "4 laxfiléer à 125 g" to "8 laxfiléer à 125 g",
        "4 steaks, 225 g each" to "8 steaks, 225 g each",
        "1 onion, cut into 2 cm pieces" to "2 onion, cut into 2 cm pieces",
        "1 onion, cut in 4 wedges" to "2 onion, cut in 4 wedges",
        "200 g chocolate (70%)" to "400 g chocolate (70%)",
        "1 dl 3% mjölk" to "2 dl 3% mjölk",
        "Salt and pepper" to "Salt and pepper",
        "A pinch of salt" to "A pinch of salt",
        "En nypa salt" to "En nypa salt",
        "A large handful of basil" to "A large handful of basil",
    )

    @Test fun `the original serving count leaves the text exactly as written`() =
        assertEquals("1 1/2  dl x", IngredientScaler.scale("1 1/2  dl x", 1.0))

    @Test fun `knows which steps mention amounts`() {
        assertTrue(IngredientScaler.mentionsAmount("Stir in 120 g of the flour."))
        assertFalse(IngredientScaler.mentionsAmount("Bake at 175 °C for 20 minutes in a 23 cm pan."))
    }

    @Test fun `reads servings`() {
        assertEquals(Servings(4.0, "servings"), Servings.parse("4"))
        assertEquals(Servings(4.0, "portioner"), Servings.parse("4 portioner"))
        assertEquals(Servings(4.0, "servings"), Servings.parse("Serves 4-6"))
        assertEquals(Servings(12.0, "cookies"), Servings.parse("Makes 12 cookies (small)"))
        assertNull(Servings.parse("one big cake"))
        assertNull(Servings.parse("23 cm cake"))
        assertNull(Servings.parse(""))
    }
}
