package com.example.nhentai.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.nhentai.data.remote.ApiException

/**
 * Full-screen states shared by every feature.
 *
 * Rate limiting gets its own treatment because it is the most likely failure
 * on this API (search is 10/min, popular is 8/min) and a plain "something went
 * wrong" leaves the user with no idea that waiting is the fix.
 */
@Composable
fun ErrorState(
    error: ApiException,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    EmptyState(
        icon = error.icon(),
        title = error.title(),
        description = error.description(),
        actionLabel = if (error.isRetryable) "Retry" else null,
        onAction = onRetry,
        modifier = modifier,
    )
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    description: String?,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        description?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (actionLabel != null && onAction != null) {
            Button(onClick = onAction, modifier = Modifier.padding(top = 8.dp)) {
                Text(actionLabel)
            }
        }
    }
}

private fun ApiException.icon(): ImageVector = when (this) {
    is ApiException.RateLimited -> Icons.Outlined.HourglassEmpty
    is ApiException.Network -> Icons.Outlined.CloudOff
    is ApiException.NotFound -> Icons.Outlined.SearchOff
    is ApiException.Unauthorized -> Icons.Outlined.WarningAmber
    else -> Icons.Outlined.WarningAmber
}

private fun ApiException.title(): String = when (this) {
    is ApiException.RateLimited -> "Slow down"
    is ApiException.Network -> "No connection"
    is ApiException.NotFound -> "Nothing here"
    is ApiException.Unauthorized -> "Not authorized"
    is ApiException.Server -> "Server error"
    is ApiException.BadRequest -> "Bad request"
    is ApiException.Serialization -> "Unexpected response"
    is ApiException.Unknown -> "Something went wrong"
}

private fun ApiException.description(): String = when (this) {
    is ApiException.RateLimited -> retryAfterSeconds
        ?.let { "nhentai limits requests per minute. Try again in ${it}s." }
        ?: "nhentai limits requests per minute. Try again shortly."
    is ApiException.Network -> "Check your connection and try again."
    is ApiException.NotFound -> "This gallery may have been removed or hidden."
    is ApiException.Unauthorized -> message
    is ApiException.Server -> "nhentai is having trouble ($code). Try again later."
    is ApiException.BadRequest -> message
    is ApiException.Serialization -> "The server returned something we could not read."
    is ApiException.Unknown -> message
}
