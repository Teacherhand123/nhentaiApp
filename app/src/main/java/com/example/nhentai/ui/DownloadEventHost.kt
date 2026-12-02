package com.example.nhentai.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.example.nhentai.R
import com.example.nhentai.data.download.DownloadEvent
import com.example.nhentai.ui.component.BannerMessage
import com.example.nhentai.ui.component.BannerQueueState
import com.example.nhentai.ui.component.BannerTone
import com.example.nhentai.ui.component.TopBannerHost
import kotlinx.coroutines.flow.Flow

/**
 * Reports download outcomes as a banner over whatever is on screen.
 *
 * # Why a banner and not a snackbar
 *
 * A snackbar sits at the bottom, where this app puts the page bar, the bottom
 * navigation and the detail screen's floating buttons. A download notice landing
 * on those covered controls the user was about to press. The banner drops in from
 * the top instead, clear of everything anchored to the bottom.
 *
 * # Why failure is stated plainly
 *
 * The alternative -- silence -- is what the app did before: a worker returning
 * `Result.failure()` leaves no observable trace, so a download that gave up was
 * indistinguishable from one still running. A blocked proxy and a slow gallery
 * looked the same. Naming the failure is the entire point of this component.
 *
 * # Why every event is collected here and nowhere else
 *
 * A download outlives every screen. Collecting per-screen would mean either
 * missing the event on the screen the user happened to be on, or showing it twice
 * when two screens were subscribed at once. The root is the only place with a
 * single subscription and a view of the whole app.
 */
@Composable
fun DownloadEventHost(
    events: Flow<DownloadEvent>,
    /** The app-wide queue; downloads share it with every other notice. */
    queue: BannerQueueState,
    /** Reveals the downloads tab, for the "View" action on a completion. */
    onOpenDownloads: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Resolved outside the effect: `stringResource` is a composition call, and the
    // collector below is a long-lived lambda that may fire after the language has
    // changed. Reading the values from composition means a notice raised now is
    // always in the language shown now.
    val queuedText = stringResource(R.string.download_queued)
    val completeText = stringResource(R.string.download_complete)
    val viewLabel = stringResource(R.string.action_view)
    val unreachableText = stringResource(R.string.download_failed_unreachable)
    val failedText = stringResource(R.string.download_failed)
    val cancelledText = stringResource(R.string.download_cancelled)

    LaunchedEffect(
        events,
        queuedText,
        completeText,
        viewLabel,
        unreachableText,
        failedText,
        cancelledText,
    ) {
        events.collect { event ->
            // `Progress` is filtered before it reaches here rather than being
            // mapped to null: assigning null would *clear* any banner the user is
            // currently reading, once per page.
            if (event is DownloadEvent.Progress) return@collect

            val message = when (event) {
                is DownloadEvent.Started -> BannerMessage(
                    text = queuedText,
                    tone = BannerTone.Info,
                )

                is DownloadEvent.Completed -> BannerMessage(
                    text = completeText,
                    tone = BannerTone.Success,
                    actionLabel = viewLabel,
                    onAction = onOpenDownloads,
                )

                is DownloadEvent.Failed -> BannerMessage(
                    // Two failures with two different meanings. Being unable to
                    // reach the server is something the user can act on; anything
                    // else is the retry budget running out.
                    text = if (event.unreachable) unreachableText else failedText,
                    tone = BannerTone.Error,
                )

                is DownloadEvent.Cancelled -> BannerMessage(
                    text = cancelledText,
                    tone = BannerTone.Info,
                )
            }

            // Queued rather than shown directly: a download can finish while a
            // settings confirmation is still on screen, and replacing it mid-read
            // is what the shared queue exists to prevent.
            queue.show(message)
        }
    }

    TopBannerHost(
        queue = queue,
        modifier = modifier,
    )
}
