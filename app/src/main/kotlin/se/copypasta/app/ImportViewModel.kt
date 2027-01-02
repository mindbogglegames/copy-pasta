package se.copypasta.app

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import se.copypasta.recipe.RecipeDraft

@Serializable
data class ImportState(
    val input: String = "",
    val loading: Boolean = false,
    val error: String? = null,
    /** The imported recipe under review, or null while still choosing what to import. */
    val draft: RecipeDraft? = null,
)

/** Drives the import flow: enter a link or text, then review the result and save it. */
class ImportViewModel(
    private val saved: SavedStateHandle,
    private val importer: RecipeImporter,
    private val recipes: RecipeDao,
) : ViewModel() {

    private val _state = MutableStateFlow(
        saved.get<String>(KEY)?.let { Json.decodeFromString<ImportState>(it) } ?: ImportState(),
    )
    val state: StateFlow<ImportState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        // A download doesn't survive the process, so restart it.
        if (state.value.loading) import()
    }

    private fun update(change: ImportState.() -> ImportState) {
        val new = _state.value.change()
        // Saved as JSON so that edits survive if Android closes the app in the background, for
        // example while the user checks something in the browser. Saved first, so that whatever
        // the screen shows can be restored.
        saved[KEY] = Json.encodeToString(new)
        _state.value = new
    }

    fun setInput(text: String) = update { copy(input = text, error = null) }

    fun startWith(shared: String) {
        update { ImportState(input = shared) }
        import()
    }

    fun import() {
        val input = state.value.input.trim()
        if (input.isEmpty()) return
        // A recipe can mention a link, so several lines are a pasted recipe rather than an address.
        val url = findUrl(input).takeIf { input.lines().count { line -> line.isNotBlank() } <= 3 }
        job?.cancel()
        update { copy(loading = true, error = null, draft = null) }
        job = viewModelScope.launch {
            val result = if (url != null) importer.fromUrl(url) else importer.fromText(input)
            update {
                when (result) {
                    is ImportResult.Success -> copy(loading = false, draft = result.draft)
                    is ImportResult.Failure -> copy(loading = false, error = result.message)
                }
            }
        }
    }

    fun cancelLoading() {
        job?.cancel()
        update { copy(loading = false) }
    }

    fun edit(draft: RecipeDraft) = update { copy(draft = draft) }

    fun discardDraft() = update { copy(draft = null) }

    fun save(onSaved: (Long) -> Unit) {
        val draft = state.value.draft ?: return
        viewModelScope.launch {
            val id = recipes.insert(draft.toRecipe(System.currentTimeMillis()))
            update { ImportState() }
            onSaved(id)
        }
    }

    private companion object {
        const val KEY = "import"
    }
}
