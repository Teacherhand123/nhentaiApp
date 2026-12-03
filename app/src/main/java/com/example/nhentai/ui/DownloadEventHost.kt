package com.example.nhentai.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import com.example.nhentai.R
import com.example.nhentai.data.download.DownloadEvent
import com.example.nhentai.ui.component.BannerMessage
import com.example.nhentai.ui.component.BannerQueueState
import com.example.nhentai.ui.component.BannerTone
import kotlinx.coroutines.flow.Flow

/**
 * Reports the end of a download as a banner over whatever is on screen.
 *
 * # What this does not do
 *
 * It does not render anything. A previous revision had this composable also
 * compose the [com.example.nhentai.ui.component.TopBannerHost], which meant the
 * banner had two owners: this one and, nominally, the root. Deleting this file
 * therefore deleted the only host, and every notice in the app went silent --
 * see the note on the call site in [NhentaiApp]. Drawing is the root's job;
 * this only feeds the queue.
 *
 * # Why every stage is announced
 *
 * A download outlives the screen it was started from, so a card turning green in
 * a tab the user is not looking at is not feedback. Each stage therefore says
 * something the user cannot learn otherwise:
 *
 * - *Started* -- the request was accepted. This matters most in the case that has
 *   no other visible effect: work queued behind an unmet network constraint does
 *   not run for minutes, and the card is on a screen the user may have left.
 * - *Completed* -- the gallery is ready, with a "View" action to go and read it.
 * - *Failed* -- otherwise `Result.failure()` is completely silent.
 * - *Cancelled* -- so a "started" notice does not stand as the last word on a
 *   download the user stopped. Worded as something that happened, not a fault.
 *
 * A burst of taps no longer produces an undismissable queue: identical messages
 * used to collide on a content-based identity (see `BannerMessage.id`), which is
 * what made announcing every stage untenable before.
 *
 * # Why failure is stated plainly
 *
 * A worker returning `Result.failure()` is otherwise completely silent, so a
 * download that gave up was indistinguishable from one still running. A blocked
 * proxy and a slow gallery looked the same.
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
) {
    // Resolved outside the effect: `stringResource` is a composition call, and the
    // collector below is a long-lived lambda that may fire after the language has
    // changed. Reading the values from composition means a notice raised now is
    // always in the language shown now.
    val startedText = stringResource(R.string.download_started)
    val completeText = stringResource(R.string.download_complete)
    val viewLabel = stringResource(R.string.action_view)
    val unreachableText = stringResource(R.string.download_failed_unreachable)
    val failedText = stringResource(R.string.download_failed)
    val cancelledText = stringResource(R.string.download_cancelled)

    LaunchedEffect(
        events,
        startedText,
        completeText,
        viewLabel,
        unreachableText,
        failedText,
        cancelledText,
    ) {
        events.collect { event ->
            val message = when (event) {
                is DownloadEvent.Started -> BannerMessage(
                    text = startedText,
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
                    // Info, not Error: nothing went wrong. The user asked for this
                    // and an error tone would be telling them off for it.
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
}
