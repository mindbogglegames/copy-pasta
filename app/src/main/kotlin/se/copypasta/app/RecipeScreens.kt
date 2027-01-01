package se.copypasta.app

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import kotlin.math.abs
import se.copypasta.recipe.IngredientScaler
import se.copypasta.recipe.Line
import se.copypasta.recipe.Servings

@Composable
internal fun BackButton(onClick: () -> Unit) {
    IconButton(onClick) { Icon(painterResource(R.drawable.ic_back), contentDescription = "Back") }
}

internal operator fun PaddingValues.plus(extraBottom: Dp) = PaddingValues(
    top = calculateTopPadding(),
    bottom = calculateBottomPadding() + extraBottom,
)

private fun summary(servings: String, totalMinutes: Int?): String {
    val serves = if (servings.toIntOrNull() != null) "$servings servings" else servings
    val time = totalMinutes?.let {
        when {
            it < 60 -> "$it min"
            it % 60 == 0 -> "${it / 60} h"
            else -> "${it / 60} h ${it % 60} min"
        }
    }
    return listOfNotNull(serves.ifBlank { null }, time).joinToString(", ")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeListScreen(recipes: List<Recipe>?, photos: PhotoStore, onImport: () -> Unit, onOpen: (Long) -> Unit) {
    Scaffold(
        topBar = { TopAppBar(title = { Text("Copy Pasta") }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                text = { Text("Import recipe") },
                icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                onClick = onImport,
            )
        },
    ) { padding ->
        when {
            recipes == null -> Unit // Still loading, which takes a moment at most.
            recipes.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding).padding(32.dp), Alignment.Center) {
                Text(
                    "No recipes yet. Import one by pasting a link, or share a page to Copy Pasta from your browser.",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> LazyColumn(contentPadding = padding + 88.dp, modifier = Modifier.fillMaxSize()) {
                items(recipes, key = { it.id }) { recipe ->
                    val details = summary(servingsText(recipe), recipe.totalMinutes)
                    ListItem(
                        supportingContent = if (details.isEmpty()) null else ({ Text(details) }),
                        leadingContent = { Thumbnail(recipe, photos) },
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { onOpen(recipe.id) },
                    ) { Text(recipe.title) }
                    HorizontalDivider()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeScreen(recipe: Recipe?, photos: PhotoStore, onServings: (Double?) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    Scaffold(topBar = { TopAppBar(title = {}, navigationIcon = { BackButton(onBack) }) }) { padding ->
        if (recipe == null) return@Scaffold
        // Recipes that don't say how much they make are scaled as "2 × the recipe".
        val original = remember(recipe.servings) { Servings.parse(recipe.servings) ?: Servings(1.0, "× the recipe") }
        val factor = (recipe.chosenServings ?: original.count) / original.count
        LazyColumn(
            contentPadding = padding + 32.dp,
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        ) {
            recipe.photo?.let { photo ->
                item {
                    AsyncImage(
                        model = photos.file(photo),
                        contentDescription = "Photo of ${recipe.title}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.padding(bottom = 16.dp).recipePhoto(),
                    )
                }
            }
            item {
                Text(recipe.title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                val details = summary("", recipe.totalMinutes)
                if (details.isNotEmpty()) {
                    Text(details, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                }
                if (recipe.sourceUrl != null) {
                    TextButton(
                        contentPadding = PaddingValues(0.dp),
                        onClick = {
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, recipe.sourceUrl.toUri()))
                            } catch (_: ActivityNotFoundException) {
                                // The phone has no browser, so there is nowhere to send the user.
                            }
                        },
                    ) { Text(recipe.sourceUrl.toUri().host ?: "Original page") }
                }
            }
            if (recipe.ingredients.isNotEmpty()) {
                item {
                    SectionTitle("Ingredients")
                    ServingsPicker(recipe.id, original, recipe.chosenServings, onServings)
                }
            }
            items(recipe.ingredients) { line ->
                if (line.heading) Subheading(line) else Text(IngredientScaler.scale(line.text, factor), Modifier.padding(vertical = 6.dp))
            }
            if (recipe.steps.isNotEmpty()) {
                item {
                    SectionTitle("Steps")
                    if (abs(factor - 1) > 0.001 && recipe.steps.any { IngredientScaler.mentionsAmount(it.text) }) {
                        Text(
                            "Amounts in the steps are for the original recipe, not for your servings.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                }
            }
            val numbers = stepNumbers(recipe.steps)
            items(recipe.steps.size) { index ->
                val line = recipe.steps[index]
                if (line.heading) {
                    Subheading(line)
                } else {
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                        Text("${numbers[index]}", Modifier.width(24.dp), color = MaterialTheme.colorScheme.primary)
                        Text(line.text, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private fun servingsText(recipe: Recipe): String {
    val chosen = recipe.chosenServings ?: return recipe.servings
    val label = Servings.parse(recipe.servings)?.label ?: return recipe.servings
    return "${countText(chosen)} $label"
}

@Composable
private fun Thumbnail(recipe: Recipe, photos: PhotoStore) {
    val shape = Modifier.size(64.dp).clip(MaterialTheme.shapes.medium)
    if (recipe.photo != null) {
        AsyncImage(photos.file(recipe.photo), contentDescription = null, shape, contentScale = ContentScale.Crop)
    } else {
        Box(shape.background(MaterialTheme.colorScheme.surfaceVariant), Alignment.Center) {
            Text(recipe.title.take(1).uppercase(), style = MaterialTheme.typography.titleLarge)
        }
    }
}

/** The number to show for each step; headings don't count. */
private fun stepNumbers(steps: List<Line>): List<Int> {
    var number = 0
    return steps.map { if (it.heading) number else ++number }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(top = 24.dp, bottom = 8.dp).semantics { heading() },
    )
}

@Composable
private fun Subheading(line: Line) {
    Text(line.text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
}
