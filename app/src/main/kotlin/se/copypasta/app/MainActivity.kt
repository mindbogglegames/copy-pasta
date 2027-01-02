package se.copypasta.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    /** Text shared from another app that the import screen has not picked up yet. */
    private var shared by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // After a rotation the old share intent is still attached, but it was usually handled already.
        shared = if (savedInstanceState == null) sharedText(intent) else savedInstanceState.getString(SHARED)
        setContent {
            CopyPastaTheme {
                Navigation(application as CopyPastaApp, shared, onSharedHandled = { shared = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        sharedText(intent)?.let { shared = it }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(SHARED, shared)
    }

    private fun sharedText(intent: Intent?): String? {
        val extra = when (intent?.action) {
            Intent.ACTION_SEND -> Intent.EXTRA_TEXT
            Intent.ACTION_PROCESS_TEXT -> Intent.EXTRA_PROCESS_TEXT
            else -> return null
        }
        // Some apps send styled text, which getStringExtra would drop.
        return intent.getCharSequenceExtra(extra)?.toString()?.takeIf { it.isNotBlank() }
    }
}

private const val SHARED = "shared"
private const val LIST = "list"
private const val IMPORT = "import"

@Composable
private fun Navigation(app: CopyPastaApp, shared: String?, onSharedHandled: () -> Unit) {
    val nav = rememberNavController()
    val importing: ImportViewModel = viewModel(
        factory = remember {
            viewModelFactory {
                initializer { ImportViewModel(createSavedStateHandle(), app.importer, app.recipes) }
            }
        },
    )

    NavHost(nav, startDestination = LIST) {
        composable(LIST) {
            val recipes by remember { app.recipes.all() }.collectAsStateWithLifecycle(null)
            RecipeListScreen(
                recipes = recipes,
                photos = app.photos,
                onImport = { nav.navigate(IMPORT) { launchSingleTop = true } },
                onOpen = { nav.navigate("recipe/$it") },
            )
        }
        composable(IMPORT) {
            val state by importing.state.collectAsStateWithLifecycle()
            val draft = state.draft
            if (draft == null) {
                ImportScreen(
                    state = state,
                    onInput = importing::setInput,
                    onImport = importing::import,
                    onCancel = importing::cancelLoading,
                    onBack = { nav.popBackStack() },
                )
            } else {
                ReviewScreen(
                    draft = draft,
                    onEdit = importing::edit,
                    onDiscard = importing::discardDraft,
                    onSave = {
                        importing.save { id ->
                            app.fetchPhotos()
                            nav.navigate("recipe/$id") { popUpTo(LIST) }
                        }
                    },
                )
            }
        }
        composable("recipe/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val id = entry.arguments!!.getLong("id")
            val recipe by remember(id) { app.recipes.byId(id) }.collectAsStateWithLifecycle(null)
            RecipeScreen(
                recipe = recipe,
                photos = app.photos,
                onServings = { servings -> app.scope.launch { app.recipes.setChosenServings(id, servings) } },
                onBack = { nav.popBackStack() },
            )
        }
    }

    LaunchedEffect(shared) {
        if (shared != null) {
            importing.startWith(shared)
            nav.navigate(IMPORT) { launchSingleTop = true }
            onSharedHandled()
        }
    }
}
