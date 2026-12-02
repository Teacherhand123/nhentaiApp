package com.example.nhentai.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.example.nhentai.R
import com.example.nhentai.domain.search.SearchQueryParser
import com.example.nhentai.ui.feature.search.SearchField
import com.example.nhentai.ui.feature.search.SearchHintBlock
import com.example.nhentai.ui.feature.search.messageFor

/**
 * The query editor, as a dialog.
 *
 * Shared by Home and the search screen rather than written twice: both are asking
 * the same question ("what do you want to search for?"), and two copies would drift.
 *
 * It stays a dialog in both places for the same reason. In the header of a screen
 * full of results, a permanent text field competes with the content and leaves too
 * little width for the sort chips; on Home there is no header at all, and a dialog
 * puts the query somewhere the user can see it without the feed rearranging itself.
 *
 * Everything typed stays local. Nothing reaches the caller until [onConfirm], so
 * whatever is behind the dialog does not rearrange itself halfway through a word.
 */
@Composable
fun SearchQueryDialog(
    /** The query to start from -- usually the one the visible results belong to. */
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    // Local copy so the dialog owns its own caret, selection and highlighting.
    var value by remember(initial) {
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }

    // Parsed here rather than read from a view model, because no view model is told
    // about this text until it is confirmed.
    val parsed = remember(value.text) { SearchQueryParser.parse(value.text) }
    val errorText = parsed.errors.firstOrNull()?.let { messageFor(it) }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    // Tapping a hint appends to what is already there rather than replacing it, so
    // the examples stay useful partway through a query.
    val appendHint: (String) -> Unit = { example ->
        val current = value.text
        val next = when {
            current.isBlank() -> example
            current.endsWith(" ") -> current + example
            else -> "$current $example"
        }
        value = TextFieldValue(next, TextRange(next.length))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.search_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SearchField(
                    value = value,
                    onValueChange = { value = it },
                    tokens = parsed.tokens,
                    onClear = { value = TextFieldValue("") },
                    onSearch = { onConfirm(value.text.trim()) },
                    modifier = Modifier.fillMaxWidth(),
                    fieldModifier = Modifier.focusRequester(focusRequester),
                )

                // The same complaint the search screen shows under its field, in the
                // one place it can be acted on while the term is still in front of
                // the user.
                errorText?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                // The syntax help, always visible rather than only when the box is
                // empty: this dialog is where someone who does not know the grammar
                // ends up, and hiding the explanation the moment they start typing
                // would take it away exactly when a half-written term got confusing.
                SearchHintBlock(onExampleClick = appendHint)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(value.text.trim()) },
                // A query the parser cannot read is not worth sending: the server
                // would return nothing and the empty result would read as "no
                // matches" rather than "the term is wrong".
                enabled = value.text.isNotBlank() && errorText == null,
            ) { Text(stringResource(R.string.search_dialog_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
