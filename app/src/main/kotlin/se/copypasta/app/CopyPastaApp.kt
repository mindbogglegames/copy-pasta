package se.copypasta.app

import android.app.Application
import androidx.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CopyPastaApp : Application() {
    val recipes: RecipeDao by lazy {
        Room.databaseBuilder(this, RecipeDatabase::class.java, "recipes.db").build().recipes()
    }
    val importer = RecipeImporter()
    val photos by lazy { PhotoStore(this, recipes) }

    /** For work that should finish even if the user leaves the screen that started it. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Gets photos for recipes saved before the app kept any, and retries failed downloads.
        fetchPhotos()
    }

    fun fetchPhotos() {
        scope.launch { photos.fetchMissing() }
    }
}
