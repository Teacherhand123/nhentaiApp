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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.nhentai.R
import com.example.nhentai.data.remote.ApiException

/**
 * Full-screen states shared by every feature.
 *
 * Rate limiting gets its own treatment because it is the most likely failure
 * on this API (search is 10/min, popular is 8/min) and a plain "something went
 * wrong" leaves the user with no idea that waiting is the fix.
 *
 * # Why every phrase here is a resource and not [ApiException.message]
 *
 * `message` is whatever OkHttp, Retrofit or the server happened to say, in
 * English, and it is the one string that cannot be translated ahead of time. The
 * cases that have a *meaning* the user can act on are therefore mapped to
 * resources by type; only the two generic cases still show the raw message, and
 * those are the ones that are already a server-generated sentence rather than a
 * transport detail.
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
        actionLabel = if (error.isRetryable) stringResource(R.string.action_retry) else null,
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

/** Headline for a failure. */
@Composable
fun ApiException.title(): String = stringResource(
    when (this) {
        is ApiException.RateLimited -> R.string.err_title_rate_limited
        is ApiException.Network -> R.string.err_title_network
        is ApiException.NotFound -> R.string.err_title_not_found
        is ApiException.Unauthorized -> R.string.err_title_unauthorized
        is ApiException.Server -> R.string.err_title_server
        is ApiException.BadRequest -> R.string.err_title_bad_request
        is ApiException.Serialization -> R.string.err_title_serialization
        is ApiException.Unknown -> R.string.err_title_unknown
    },
)

/**
 * One line explaining the failure.
 *
 * Unauthorized, bad request and unknown deliberately surface [ApiException.message]:
 * those are the cases where the server said something specific ("this gallery is
 * blacklisted", "too many requests"), and replacing it with a generic sentence
 * would throw away the only useful information available.
 */
@Composable
fun ApiException.description(): String = when (this) {
    is ApiException.RateLimited -> retryAfterSeconds
        ?.let { stringResource(R.string.err_desc_rate_limited_seconds, it) }
        ?: stringResource(R.string.err_desc_rate_limited)
    is ApiException.Network -> stringResource(R.string.err_desc_network)
    is ApiException.NotFound -> stringResource(R.string.err_desc_not_found)
    is ApiException.Unauthorized -> message
    is ApiException.Server -> stringResource(R.string.err_desc_server, code)
    is ApiException.BadRequest -> message
    is ApiException.Serialization -> stringResource(R.string.err_desc_serialization)
    is ApiException.Unknown -> message
}
