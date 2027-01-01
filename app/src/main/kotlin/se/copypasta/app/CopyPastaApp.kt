package se.copypasta.app

import android.app.Application
import androidx.room.Room

class CopyPastaApp : Application() {
    val recipes: RecipeDao by lazy {
        Room.databaseBuilder(this, RecipeDatabase::class.java, "recipes.db").build().recipes()
    }
    val importer = RecipeImporter()
}
