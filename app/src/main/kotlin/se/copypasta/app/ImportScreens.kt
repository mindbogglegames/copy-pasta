package se.copypasta.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import se.copypasta.recipe.Line
import se.copypasta.recipe.RecipeDraft

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportScreen(
    state: ImportState,
    onInput: (String) -> Unit,
    onImport: () -> Unit,
    onCancel: () -> Unit,
    onBack: () -> Unit,
) {
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = { TopAppBar(title = { Text("Import recipe") }, navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        Column(
            Modifier.padding(padding).imePadding().fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = state.input,
                onValueChange = onInput,
                label = { Text("Link or recipe text") },
                supportingText = {
                    Text(state.error ?: "Paste a web address. If a site can't be read, paste the recipe's text instead.")
                },
                isError = state.error != null,
                enabled = !state.loading,
                maxLines = 12,
                modifier = Modifier.fillMaxWidth(),
            )
            if (state.loading) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Text("Reading the recipe", Modifier.weight(1f))
                    TextButton(onCancel) { Text("Cancel") }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onImport, enabled = state.input.isNotBlank()) { Text("Import") }
                    TextButton(
                        onClick = {
                            scope.launch {
                                val clip = clipboard.getClipEntry()?.clipData
                                val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                                if (!text.isNullOrBlank()) onInput(text.trim())
                            }
                        },
                    ) { Text("Paste") }
                }
            }
        }
    }
}

/** Lets the user check and correct an imported recipe before it is saved. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    draft: RecipeDraft,
    onEdit: (RecipeDraft) -> Unit,
    onDiscard: () -> Unit,
    onSave: () -> Unit,
) {
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    BackHandler { confirmDiscard = true }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard this recipe?") },
            text = { Text("It hasn't been saved.") },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onDiscard() }) { Text("Discard") }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep") } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Check recipe") },
                navigationIcon = { BackButton { confirmDiscard = true } },
                actions = {
                    Button(onSave, enabled = draft.title.isNotBlank(), modifier = Modifier.padding(end = 8.dp)) { Text("Save") }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = padding + 32.dp,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.imePadding().fillMaxSize().padding(horizontal = 16.dp),
        ) {
            if (draft.guessed) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Text(
                            "This is a best guess from the text. Check that nothing is missing or extra.",
                            Modifier.padding(16.dp),
                        )
                    }
                }
            }
            draft.imageUrl?.let { url ->
                item { PhotoPreview(url, onRemove = { onEdit(draft.copy(imageUrl = null)) }) }
            }
            item {
                OutlinedTextField(
                    value = draft.title,
                    onValueChange = { onEdit(draft.copy(title = it)) },
                    label = { Text("Title") },
                    isError = draft.title.isBlank(),
                    supportingText = if (draft.title.isBlank()) ({ Text("Give the recipe a title to save it.") }) else null,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                OutlinedTextField(
                    value = draft.servings,
                    onValueChange = { onEdit(draft.copy(servings = it)) },
                    label = { Text("Servings") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            lineEditor("Ingredients", "ingredient", draft.ingredients) { onEdit(draft.copy(ingredients = it)) }
            lineEditor("Steps", "step", draft.steps) { onEdit(draft.copy(steps = it)) }
        }
    }
}

@Composable
private fun PhotoPreview(url: String, onRemove: () -> Unit) {
    // A broken photo link is no use to the user, so show nothing for it.
    var failed by remember(url) { mutableStateOf(false) }
    if (failed) return
    Column {
        AsyncImage(
            model = photoRequest(LocalContext.current, url),
            contentDescription = "Photo from the recipe page",
            contentScale = ContentScale.Crop,
            onError = { failed = true },
            modifier = Modifier.recipePhoto(),
        )
        TextButton(onRemove) { Text("Remove photo") }
    }
}

private fun LazyListScope.lineEditor(
    title: String,
    noun: String,
    lines: List<Line>,
    onChange: (List<Line>) -> Unit,
) {
    item { SectionTitle(title) }
    items(lines.size) { index ->
        val line = lines[index]
        fun replace(new: Line) = onChange(lines.toMutableList().also { it[index] = new })
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                OutlinedTextField(
                    value = line.text,
                    onValueChange = { replace(line.copy(text = it)) },
                    label = if (line.heading) ({ Text("Heading") }) else null,
                    textStyle = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.fillMaxWidth(),
                )
                // A line added by hand has no original to compare with.
                if (line.converted && line.original.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Original: ${line.original}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f).padding(start = 16.dp),
                        )
                        TextButton(onClick = { replace(line.copy(text = line.original)) }) { Text("Use") }
                    }
                }
            }
            IconButton(
                onClick = { onChange(lines.filterIndexed { i, _ -> i != index }) },
                modifier = Modifier.heightIn(min = 56.dp),
            ) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = "Remove $noun")
            }
        }
    }
    item {
        TextButton(onClick = { onChange(lines + Line(text = "", original = "")) }) { Text("Add $noun") }
    }
}
