package se.copypasta.app

import android.util.Log
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.HttpStatusException
import org.jsoup.Jsoup
import org.jsoup.UnsupportedMimeTypeException
import org.jsoup.nodes.Document
import se.copypasta.recipe.RecipeDraft
import se.copypasta.recipe.RecipeParser
import se.copypasta.recipe.TextRecipeParser
import se.copypasta.recipe.toMetric

sealed interface ImportResult {
    data class Success(val draft: RecipeDraft) : ImportResult

    /** [message] says what went wrong in words the user can act on. */
    data class Failure(val message: String) : ImportResult
}

class RecipeImporter(private val fetch: (String) -> Document = ::download) {

    suspend fun fromUrl(url: String): ImportResult = withContext(Dispatchers.IO) {
        // Claude shows chats only in a real browser, so downloading one can't work.
        if (CLAUDE_LINK.containsMatchIn(url)) {
            return@withContext ImportResult.Failure(
                "That's a link to the Claude chat, which the app can't read. Copy the recipe text in Claude and paste it here instead.",
            )
        }
        try {
            read(fetch(url), url)
        } catch (e: HttpStatusException) {
            ImportResult.Failure(
                when (e.statusCode) {
                    404, 410 -> "That page doesn't exist. Check the address."
                    401, 402, 403, 429, 503 -> "The site blocked the app from reading the page. You can copy the recipe text and paste it instead."
                    else -> "The site answered with an error (${e.statusCode}). Try again later."
                },
            )
        } catch (e: UnsupportedMimeTypeException) {
            ImportResult.Failure("That address is a file, not a web page.")
        } catch (e: UnknownHostException) {
            ImportResult.Failure("Couldn't reach the site. Check the address and your internet connection.")
        } catch (e: SocketTimeoutException) {
            ImportResult.Failure("The site took too long to answer. Try again.")
        } catch (e: IOException) {
            ImportResult.Failure("Couldn't load the page. Check your internet connection and try again.")
        } catch (e: IllegalArgumentException) {
            ImportResult.Failure("That isn't a web address.")
        }
    }

    private fun read(page: Document, url: String): ImportResult = try {
        // The address after redirects is the one worth keeping.
        val draft = RecipeParser.parsePage(page, page.location().ifBlank { url })
        if (draft == null) ImportResult.Failure("No recipe found on that page. You can copy the recipe text and paste it instead.")
        else ImportResult.Success(draft.toMetric())
    } catch (e: RuntimeException) {
        // Pages come in every shape, and one that trips up the parser shouldn't close the app.
        Log.e("RecipeImporter", "Could not read $url", e)
        ImportResult.Failure("The app couldn't make sense of that page. You can copy the recipe text and paste it instead.")
    }

    suspend fun fromText(text: String): ImportResult = withContext(Dispatchers.Default) {
        val draft = TextRecipeParser.parsePasted(text)
        if (draft == null) ImportResult.Failure("No ingredients found in that text. Include the lines with amounts, such as \"2 dl milk\".")
        else ImportResult.Success(draft.toMetric())
    }
}

private val CLAUDE_LINK = Regex("""^https?://(?:www\.)?claude\.ai(?:/|$)""", RegexOption.IGNORE_CASE)

/** Many recipe sites turn away clients that don't look like a browser. */
internal const val USER_AGENT =
    "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36"

private fun download(url: String): Document =
    Jsoup.connect(url)
        .userAgent(USER_AGENT)
        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        .header("Accept-Language", "sv-SE,sv;q=0.9,en;q=0.8")
        .timeout(20_000)
        .maxBodySize(10 * 1024 * 1024)
        .get()

/** Finds the web address in pasted or shared text, which often has a title in front of it. */
fun findUrl(text: String): String? {
    Regex("""https?://\S+""", RegexOption.IGNORE_CASE).find(text)?.let {
        return it.value.trimEnd('.', ',', ')', '"', '\'', '>')
    }
    val bare = text.trim()
    return if (Regex("""(?:[\w-]+\.)+\p{L}{2,}(?:/\S*)?""").matches(bare)) "https://$bare" else null
}
