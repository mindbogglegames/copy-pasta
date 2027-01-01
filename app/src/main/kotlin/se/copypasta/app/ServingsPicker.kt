package se.copypasta.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor
import se.copypasta.recipe.Servings

internal fun countText(count: Double): String =
    if (count == floor(count)) count.toLong().toString() else count.toString()

/** Steps in whole servings, with a half below one so that "1 loaf" can be halved. */
internal fun nextDown(count: Double): Double = if (count <= 1) 0.5 else ceil(count) - 1

internal fun nextUp(count: Double): Double = if (count < 1) 1.0 else floor(count) + 1

internal fun parseCount(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it <= 999 }

/** Changes how many servings the ingredients are shown for. [onChoose] gets null for the original. */
@Composable
internal fun ServingsPicker(recipeId: Long, original: Servings, chosen: Double?, onChoose: (Double?) -> Unit) {
    // The text is kept here because storing it is not instant, and a field that lags loses typing.
    var text by rememberSaveable(recipeId) { mutableStateOf(countText(chosen ?: original.count)) }
    val focus = LocalFocusManager.current
    val count = parseCount(text) ?: chosen ?: original.count

    fun choose(new: Double) {
        text = countText(new)
        onChoose(new.takeIf { it != original.count })
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = 8.dp),
    ) {
        FilledTonalIconButton(onClick = { choose(nextDown(count)) }, enabled = count > 0.5) {
            Icon(painterResource(R.drawable.ic_remove), contentDescription = "Fewer")
        }
        OutlinedTextField(
            value = text,
            onValueChange = { typed ->
                text = typed
                parseCount(typed)?.let { new -> onChoose(new.takeIf { it != original.count }) }
            },
            isError = parseCount(text) == null,
            singleLine = true,
            textStyle = LocalTextStyle.current.copy(textAlign = TextAlign.Center),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            modifier = Modifier.width(72.dp).semantics { contentDescription = "Number of ${original.label}" },
        )
        FilledTonalIconButton(onClick = { choose(nextUp(count)) }, enabled = count < 999) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = "More")
        }
        Text(original.label, Modifier.weight(1f))
        if (chosen != null) TextButton(onClick = { choose(original.count) }) { Text("Reset") }
    }
}
