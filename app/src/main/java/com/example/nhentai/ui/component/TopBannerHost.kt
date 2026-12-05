package com.example.nhentai.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** How urgent a banner is, which decides its icon and colour. */
enum class BannerTone {
    /** Something the user asked for happened. */
    Info,

    /** It worked. */
    Success,

    /** It did not work, and the user may need to act. */
    Error,
}

/**
 * One banner: a short line, a tone, and optionally a reply.
 *
 * [id] is the identity the queue and the host key everything on, and it is
 * deliberately *not* part of the data class's constructor.
 *
 * # Why an identity separate from the content
 *
 * Two banners can carry identical text -- tapping download twice in a row
 * produces two notices with the same wording -- and they are still two separate
 * messages that must each be shown and each be completed.
 *
 * Everything that went wrong in this file's earlier revisions came from using the
 * *content* as the identity:
 *
 * - The queue kept completion handles in a `Map<BannerMessage, …>`. Because the
 *   data class compares by content, the second identical message overwrote the
 *   first one's handle, and the first `show()` call waited forever.
 * - The host deduplicated arrivals on `(text, tone)`. To stop a repeated message
 *   re-arming itself it stopped clearing that record, which meant a genuinely
 *   new message with the same wording was never shown at all.
 *
 * Declaring [id] in the class body (rather than as a parameter) keeps it out of
 * `equals`, `hashCode` and `toString`, while `copy()` correctly produces a new
 * one -- a copy *is* a new message. Identity is now something the type cannot get
 * wrong.
 */
data class BannerMessage(
    val text: String,
    val tone: BannerTone = BannerTone.Info,
    /** Label for a single action button, or null for none. */
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
) {
    /** Unique per instance and unrelated to [text]. See the note on the class. */
    val id: Any = Any()
}

/**
 * Queues banners so several can be asked for in quick succession.
 *
 * This exists because every transient message in the app now goes through one
 * host at the root, and a host can show one banner at a time. Without a queue a
 * second message arriving while the first is still up would either replace it
 * mid-read or be lost, depending on how the caller was wired -- and the callers
 * are screens that cannot know what else is on screen.
 *
 * `SnackbarHostState` plays exactly this role for snackbars, which is what this
 * replaces; the semantics are kept deliberately similar so the migration is one
 * of plumbing rather than of behaviour.
 *
 * # Why the queue holds entries and not messages
 *
 * Each queued item is an [Entry] pairing the message with its own completion
 * handle. The handles are never stored in a map keyed by the message, which is
 * what used to make two identical messages collide -- see the note on
 * [BannerMessage.id].
 *
 * # Why every wait is bounded
 *
 * [show] suspends until its banner has left the screen, matching
 * `showSnackbar`, and callers collect their event flows inside that suspension.
 * A `Flow.collect` does not pull the next element until the previous lambda
 * returns, so a completion that never arrives does not lose one banner: it stops
 * that screen's notices for the rest of the process, and can apply backpressure
 * to the producer behind the flow as well.
 *
 * The host is therefore not the only thing keeping this honest.
 * [MAX_SHOW_MILLIS] is a floor on the damage if it ever fails to call
 * [onFinished] -- because it was removed from the composition, because an
 * animation threw, or because a future change forgot to mount it, which is
 * exactly what happened to this file once already. A timed-out banner is dropped
 * silently: a notice is best-effort, and one nobody can see is worth less than
 * the notices queued behind it.
 */
class BannerQueueState {

    private class Entry(
        val message: BannerMessage,
        val done: CompletableDeferred<Unit> = CompletableDeferred(),
    )

    private val queued = ArrayDeque<Entry>()

    /** The banner being shown right now, or null when nothing is. */
    var current by mutableStateOf<BannerMessage?>(null)
        private set

    /** The entry backing [current], so completion can be matched by identity. */
    private var showing: Entry? = null

    /**
     * Shows [message] after whatever is already up, and returns when it is gone.
     *
     * Suspending to match `SnackbarHostState.showSnackbar`, so an effect that was
     * written against a snackbar keeps working unchanged. The value it returns is
     * meaningless -- a banner has no result beyond "seen" -- and is Unit for the
     * same reason.
     *
     * Returns after [MAX_SHOW_MILLIS] at the latest even if the banner is never
     * acknowledged, having removed it from the queue on the way out.
     */
    suspend fun show(message: BannerMessage) {
        val entry = Entry(message)
        queued += entry
        promoteIfIdle()

        val acknowledged = withTimeoutOrNull(MAX_SHOW_MILLIS) { entry.done.await() }
        // Timed out: the host never finished this one, so take it back rather
        // than leave it occupying the screen and blocking everything behind it.
        if (acknowledged == null) discard(entry)
    }

    /**
     * Non-suspending form, for callers with no coroutine to wait in.
     *
     * The banner is queued and shown like any other; nothing waits for it. It is
     * still removable by [discard] if the host never acknowledges it, so a
     * message posted this way cannot wedge the queue either.
     */
    fun showNow(message: BannerMessage) {
        queued += Entry(message)
        promoteIfIdle()
    }

    /** Called by the host once a banner has finished its exit animation. */
    internal fun onFinished(message: BannerMessage) {
        val entry = showing ?: return
        if (entry.message.id !== message.id) return

        showing = null
        current = null
        entry.done.complete(Unit)
        promoteIfIdle()
    }

    /** Removes [entry] wherever it is, and unblocks its waiter. */
    private fun discard(entry: Entry) {
        queued.remove(entry)
        if (showing === entry) {
            showing = null
            current = null
        }
        entry.done.complete(Unit)
        promoteIfIdle()
    }

    private fun promoteIfIdle() {
        if (showing != null) return
        val next = queued.removeFirstOrNull() ?: return
        showing = next
        current = next.message
    }
}

/**
 * Shows one [BannerMessage] at a time, sliding down from the top.
 *
 * # Why the top, and why not a snackbar
 *
 * A download can finish while the user is reading a gallery, scrolling the feed,
 * or sitting on a settings page. A snackbar at the bottom competes with the page
 * bar, the bottom navigation and the detail screen's floating buttons -- it was
 * landing on top of controls the user was about to press. A banner that drops in
 * from above the content reads as a notification, stays clear of everything
 * anchored to the bottom, and is what the system itself does for this kind of
 * message.
 *
 * # Why the host is always composed
 *
 * `AnimatedVisibility` only animates a change of `visible`. Two arrangements that
 * look equivalent are not:
 *
 * - Wrapping the whole host in `if (message != null)` means the composable is
 *   created already visible, so `enter` never runs, and on the way out there is
 *   nothing left to animate.
 * - Returning early while `shown == null` removes the animation's own state along
 *   with it, so the frame that sets a message has nothing to animate either.
 *
 * Keeping the host composed with a plain boolean and holding the last message
 * until the exit finishes is what makes both directions actually run.
 *
 * # One host, one queue
 *
 * Every transient message in the app goes through this, so [queue] is what makes
 * several speakers safe. A screen that emits while another screen's banner is up
 * gets its message shown afterwards rather than overwriting it -- the situation
 * `SnackbarHostState` used to handle, and the reason this exists in the same
 * shape.
 *
 * # Why the effect is keyed on the identity
 *
 * It used to be keyed on a counter that was bumped whenever `(text, tone)`
 * changed, because the message itself carries an `onAction` lambda that is a new
 * instance on every recomposition of the caller -- keying on the message would
 * restart the dwell countdown constantly. The counter then needed a "have I seen
 * this already" record to stop a repeated message re-arming itself, and that
 * record was never cleared, so an identical *new* message was never shown.
 *
 * Keying on [BannerMessage.id] removes the whole problem: it is stable across
 * recompositions and unique across arrivals, so each banner starts exactly one
 * dwell and no bookkeeping is required.
 */
@Composable
fun TopBannerHost(
    queue: BannerQueueState,
    modifier: Modifier = Modifier,
) {
    // What is currently drawn. Kept after the queue moves on, so the exit
    // transition still has content.
    var shown by remember { mutableStateOf<BannerMessage?>(null) }
    var visible by remember { mutableStateOf(false) }

    val message = queue.current

    // The identity that drives the effect, read through `rememberUpdatedState` so
    // the effect body always sees the latest message without being keyed on it.
    val latest by rememberUpdatedState(message)

    LaunchedEffect(latest?.id) {
        val current = latest ?: return@LaunchedEffect
        shown = current
        visible = true
        delay(dwellMillis(current))
        visible = false
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = tween(ENTER_MILLIS),
            // From higher than its own height, which is what makes it read as
            // "dropping in" rather than "fading in slightly higher".
            initialOffsetY = { -it * 2 },
        ) + fadeIn(animationSpec = tween(ENTER_MILLIS)),
        exit = slideOutVertically(
            animationSpec = tween(EXIT_MILLIS),
            targetOffsetY = { -it * 2 },
        ) + fadeOut(animationSpec = tween(EXIT_MILLIS)),
        modifier = modifier,
    ) {
        // The last message, held so the slide-out is not empty.
        val current = shown ?: return@AnimatedVisibility
        Banner(current = current, onDismiss = { visible = false })
    }

    // Cleared only once the exit has finished. `visible` going false while the
    // host is still composed is the signal: by the time this delay elapses the
    // slide-out has been drawn for its whole duration.
    LaunchedEffect(visible) {
        if (!visible && shown != null) {
            delay(EXIT_MILLIS.toLong())
            val finished = shown
            shown = null
            // Told only after the animation, so the next banner does not slide in
            // on top of one that is still sliding out.
            if (finished != null) queue.onFinished(finished)
        }
    }
}

/** The banner itself: icon, text, and an optional action. */
@Composable
private fun Banner(
    current: BannerMessage,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            // Cleared of the status bar, then a small gap so the card floats
            // rather than sitting flush against the clock.
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(top = 8.dp),
        // A capsule: the ends are fully rounded, so the height decides the shape
        // rather than a fixed radius that reads as a rounded rectangle.
        // `CircleShape` clamps to half the smaller dimension on its own, which is
        // what makes this stay a capsule at any content height instead of turning
        // into a stadium only when the row happens to be tall enough.
        shape = CircleShape,
        // A container derived from the accent, not the inverse pair.
        //
        // `inverseSurface` is a fixed grey-black in every theme by design -- it
        // exists for surfaces that must stand apart from the colour scheme, which
        // is why the banner ignored the accent entirely. These containers are
        // tinted from the same seed as everything else, so a banner belongs to the
        // app the user has themed.
        color = current.tone.container(),
        contentColor = current.tone.onContainer(),
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = current.tone.icon(),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = current.tone.tint(),
            )

            Text(
                text = current.text,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                // Set explicitly rather than inherited from the `Surface`'s
                // `contentColor`. It inherits correctly, but this is the one
                // element whose legibility is the whole message: a banner is read
                // for half a second and it is a single line, so there is no
                // context to recover a wrong colour from. Naming the pair here also
                // keeps it with [BannerTone.onContainer], which is the function
                // that decides it.
                color = current.tone.onContainer(),
                modifier = Modifier.weight(1f),
            )

            if (current.actionLabel != null && current.onAction != null) {
                TextButton(
                    onClick = {
                        current.onAction.invoke()
                        onDismiss()
                    },
                ) {
                    Text(
                        text = current.actionLabel,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

private fun BannerTone.icon(): ImageVector = when (this) {
    BannerTone.Info -> Icons.Outlined.Download
    BannerTone.Success -> Icons.Outlined.CheckCircle
    BannerTone.Error -> Icons.Outlined.ErrorOutline
}

/**
 * Background of the banner for this tone.
 *
 * Info and success use the accent's own containers, so the banner is the same
 * colour family as the rest of the app. Error deliberately does not: an error
 * tinted with the user's accent would stop reading as an error, which is the same
 * reason the theme pins its `error` role to a fixed red.
 */
@Composable
private fun BannerTone.container(): Color = when (this) {
    BannerTone.Info, BannerTone.Success -> MaterialTheme.colorScheme.primaryContainer
    BannerTone.Error -> MaterialTheme.colorScheme.errorContainer
}

/** Content colour paired with [container]. */
@Composable
private fun BannerTone.onContainer(): Color = when (this) {
    BannerTone.Info, BannerTone.Success -> MaterialTheme.colorScheme.onPrimaryContainer
    BannerTone.Error -> MaterialTheme.colorScheme.onErrorContainer
}

/** Icon tint: the accent itself, or the error red for a failure. */
@Composable
private fun BannerTone.tint(): Color = when (this) {
    BannerTone.Info, BannerTone.Success -> MaterialTheme.colorScheme.primary
    BannerTone.Error -> MaterialTheme.colorScheme.error
}

/**
 * How long a banner stays up.
 *
 * Four seconds when there is an action to consider or something went wrong, two
 * when it is a plain confirmation the user has already moved on from.
 *
 * Six and three were the first values; six read as the notice being stuck, which
 * is the worst thing a transient message can do.
 */
private fun dwellMillis(message: BannerMessage): Long =
    if (message.actionLabel != null || message.tone == BannerTone.Error) 4_000L else 2_000L

private const val ENTER_MILLIS = 220
private const val EXIT_MILLIS = 180

/**
 * Ceiling on how long one banner may block its caller.
 *
 * Comfortably longer than the longest dwell plus both animations, so it never
 * fires in normal operation; it exists only to stop a missing acknowledgement
 * from wedging a screen's notices for the rest of the process. See
 * [BannerQueueState].
 */
private const val MAX_SHOW_MILLIS = 6_000L
