package se.copypasta.app

import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import se.copypasta.recipe.Line
import se.copypasta.recipe.RecipeDraft

@Entity(tableName = "recipes")
data class Recipe(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val servings: String,
    val totalMinutes: Int?,
    val ingredients: List<Line>,
    val steps: List<Line>,
    val sourceUrl: String?,
    val imageUrl: String?,
    val createdAt: Long,
    /** File name in [PhotoStore], or null while there is no photo on the phone. */
    val photo: String? = null,
    /** The number of servings the user picked, or null for what the recipe says. */
    val chosenServings: Double? = null,
)

fun RecipeDraft.toRecipe(createdAt: Long) = Recipe(
    title = title.trim(),
    servings = servings.trim(),
    totalMinutes = totalMinutes,
    ingredients = ingredients.filter { it.text.isNotBlank() },
    steps = steps.filter { it.text.isNotBlank() },
    sourceUrl = sourceUrl,
    imageUrl = imageUrl,
    createdAt = createdAt,
)

@Dao
interface RecipeDao {
    @Query("SELECT * FROM recipes ORDER BY createdAt DESC, id DESC")
    fun all(): Flow<List<Recipe>>

    @Query("SELECT * FROM recipes WHERE id = :id")
    fun byId(id: Long): Flow<Recipe?>

    @Insert
    suspend fun insert(recipe: Recipe): Long

    @Query("SELECT * FROM recipes WHERE imageUrl IS NOT NULL")
    suspend fun withImageUrl(): List<Recipe>

    @Query("UPDATE recipes SET photo = :photo WHERE id = :id")
    suspend fun setPhoto(id: Long, photo: String)

    @Query("UPDATE recipes SET chosenServings = :servings WHERE id = :id")
    suspend fun setChosenServings(id: Long, servings: Double?)

    @Delete
    suspend fun delete(recipe: Recipe)
}

class LineListConverter {
    private val json = Json { ignoreUnknownKeys = true }

    @TypeConverter
    fun toJson(lines: List<Line>): String = json.encodeToString(lines)

    @TypeConverter
    fun fromJson(text: String): List<Line> = json.decodeFromString(text)
}

@Database(entities = [Recipe::class], version = 2, autoMigrations = [AutoMigration(from = 1, to = 2)])
@TypeConverters(LineListConverter::class)
abstract class RecipeDatabase : RoomDatabase() {
    abstract fun recipes(): RecipeDao
}
