package se.copypasta.app

import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.jsoup.HttpStatusException
import org.jsoup.Jsoup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import se.copypasta.recipe.Line

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ImportTest {
    private val database =
        Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), RecipeDatabase::class.java).build()
    private val page = Jsoup.parse(
        """<script type="application/ld+json">{"@type":"Recipe","name":"Bread","recipeIngredient":["2 cups flour"],
        "recipeInstructions":["Bake at 450°F."]}</script>""",
        "https://example.com/bread",
    )

    @Before fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)

    @After fun tearDown() {
        Dispatchers.resetMain()
        database.close()
    }

    private fun viewModel(saved: SavedStateHandle = SavedStateHandle(), importer: RecipeImporter = RecipeImporter { page }) =
        ImportViewModel(saved, importer, database.recipes())

    private suspend fun ImportViewModel.finished() = state.first { !it.loading }

    @Test fun `a shared link is imported, edited and saved`() = runBlocking {
        val model = viewModel()
        model.startWith("Look at this! https://example.com/bread")
        val draft = model.finished().draft!!
        assertEquals(Line("240 g flour", "2 cups flour"), draft.ingredients.single())

        model.edit(draft.copy(title = "My bread", steps = draft.steps + Line("")))
        var savedId = 0L
        model.save { savedId = it }
        val recipe = database.recipes().all().first { it.isNotEmpty() }.single()
        assertEquals("My bread", recipe.title)
        assertEquals(listOf(Line("Bake at 230 °C.", "Bake at 450°F.")), recipe.steps)
        assertEquals(recipe, database.recipes().byId(recipe.id).first())
        assertNull(model.state.first { it.draft == null }.error)
    }

    @Test fun `an unsaved review survives the app being closed`() = runBlocking {
        val saved = SavedStateHandle()
        viewModel(saved).apply {
            startWith("https://example.com/bread")
            finished()
        }
        assertEquals("Bread", viewModel(saved).state.value.draft?.title)
    }

    @Test fun `several lines of text are read as a recipe even with a link in them`() = runBlocking {
        val model = viewModel(importer = RecipeImporter { throw IOException("should not be called") })
        model.setInput("Soup\n\n2 carrots\n1 onion\nhttps://example.com\nBoil it all for a while.")
        model.import()
        assertEquals("Soup", model.finished().draft?.title)
    }

    @Test fun `failures explain what to do`() = runBlocking {
        suspend fun errorFrom(importer: RecipeImporter) =
            viewModel(importer = importer).apply { startWith("https://example.com") }.finished().error

        assertTrue(errorFrom(RecipeImporter { throw HttpStatusException("no", 403, it) })!!.contains("blocked"))
        assertTrue(errorFrom(RecipeImporter { Jsoup.parse("<p>News</p>") })!!.contains("No recipe found"))
        assertNotNull(errorFrom(RecipeImporter { throw IOException() }))
    }

    @Test fun `finds the address in pasted text`() {
        assertEquals("https://ica.se/recept/1", findUrl("Köttbullar https://ica.se/recept/1."))
        assertEquals("https://www.koket.se/a-b", findUrl(" www.koket.se/a-b "))
        assertNull(findUrl("2 dl mjölk"))
        assertNull(findUrl("Pancakes"))
    }
}
