package se.copypasta.app

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import java.io.File
import java.io.IOException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Keeps recipe photos on the phone, so that they show without a connection. */
class PhotoStore(private val context: Context, private val recipes: RecipeDao) {
    // Not backed up: photos would fill Android's 25 MB backup limit, and can be downloaded again.
    private val folder = File(context.noBackupFilesDir, "photos")
    private val oneAtATime = Mutex()

    fun file(name: String) = File(folder, name)

    /** Downloads the photo of every recipe that has one on its page but not on the phone. */
    suspend fun fetchMissing() = oneAtATime.withLock {
        for (recipe in recipes.withImageUrl()) {
            if (recipe.photo != null && file(recipe.photo).exists()) continue
            val name = "${recipe.id}.jpg"
            if (download(recipe.imageUrl!!, file(name))) recipes.setPhoto(recipe.id, name)
        }
    }

    private suspend fun download(url: String, target: File): Boolean {
        val result = SingletonImageLoader.get(context).execute(
            photoRequest(context, url).newBuilder().size(MAX_SIDE).allowHardware(false).build(),
        )
        return when (result) {
            is ErrorResult -> {
                Log.w("PhotoStore", "No photo from $url", result.throwable)
                false
            }
            is SuccessResult -> try {
                folder.mkdirs()
                // Written under another name first, so a half-written file is never shown.
                val partial = File(folder, "${target.name}.part")
                partial.outputStream().use { result.image.toBitmap().compress(Bitmap.CompressFormat.JPEG, 85, it) }
                partial.renameTo(target)
            } catch (e: IOException) {
                Log.w("PhotoStore", "Could not store photo", e)
                false
            }
        }
    }

    private companion object {
        const val MAX_SIDE = 1600
    }
}

internal fun photoRequest(context: Context, url: String): ImageRequest =
    ImageRequest.Builder(context)
        .data(url)
        .httpHeaders(NetworkHeaders.Builder().set("User-Agent", USER_AGENT).build())
        .build()

/** The size and shape of a recipe's main photo. */
internal fun Modifier.recipePhoto() = fillMaxWidth().aspectRatio(16f / 10f).clip(RoundedCornerShape(16.dp))
