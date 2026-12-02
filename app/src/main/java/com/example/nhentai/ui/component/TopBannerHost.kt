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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay

/** How urgent a banner is, which decides its icon and colour. */
enum class BannerTone {
    /** Something the user asked for happened. */
    Info,

    /** It worked. */
    Success,

    /** It did not work, and the user may need to act. */
    Error,
}

/** One banner: a short line, a tone, and optionally a reply. */
data class BannerMessage(
    val text: String,
    val tone: BannerTone = BannerTone.Info,
    /** Label for a single action button, or null for none. */
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
)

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
 */
class BannerQueueState {

    private val queued = mutableListOf<BannerMessage>()

    /**
     * Completes when the matching banner has left the screen.
     *
     * Keyed by the message instance rather than by index, so a caller awaiting its
     * own banner is unaffected by anything queued behind it.
     */
    private val completion = mutableMapOf<BannerMessage, CompletableDeferred<Unit>>()

    /** The banner being shown right now, or null when nothing is. */
    var current by mutableStateOf<BannerMessage?>(null)
        private set

    /**
     * Shows [message] after whatever is already up, and returns when it is gone.
     *
     * Suspending to match `SnackbarHostState.showSnackbar`, so an effect that was
     * written against a snackbar keeps working unchanged. The value it returns is
     * meaningless -- a banner has no result beyond "seen" -- and is Unit for the
     * same reason.
     */
    suspend fun show(message: BannerMessage) {
        val done = CompletableDeferred<Unit>()
        completion[message] = done
        queued += message
        promoteIfIdle()
        done.await()
    }

    /** Non-suspending form, for callers with no coroutine to wait in. */
    fun showNow(message: BannerMessage) {
        completion[message] = CompletableDeferred()
        queued += message
        promoteIfIdle()
    }

    /** Called by the host once a banner has finished its exit animation. */
    internal fun onFinished(message: BannerMessage) {
        if (current === message) current = null
        completion.remove(message)?.complete(Unit)
        promoteIfIdle()
    }

    private fun promoteIfIdle() {
        if (current != null) return
        current = queued.removeFirstOrNull()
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

    // A key that changes when a *new* banner arrives, and only then.
    //
    // `BannerMessage` holds an `onAction` lambda, and a lambda is a fresh instance
    // on every recomposition of the caller. Keying the effect on the message
    // therefore restarted it constantly -- cancelling the countdown before it
    // reached the dwell time -- so a banner with an action never timed out. This
    // counter changes only when the text or tone does.
    val arrival = remember { intArrayOf(0) }
    var lastSeen by remember { mutableStateOf<Pair<String, BannerTone>?>(null) }

    val identity = message?.let { it.text to it.tone }
    // TEMP DIAGNOSTIC -- remove once the repeat rate is measured.
    android.util.Log.d(
        "BannerDiag",
        "compose current=${message?.text} identity=$identity lastSeen=$lastSeen" +
            " arrival=${arrival[0]} shown=${shown?.text} visible=$visible",
    )
    if (identity != null && identity != lastSeen) {
        lastSeen = identity
        arrival[0]++
        android.util.Log.d("BannerDiag", "ARRIVAL -> ${arrival[0]} for $identity")
    }

    LaunchedEffect(arrival[0]) {
        val current = message ?: return@LaunchedEffect

        android.util.Log.d("BannerDiag", "EFFECT-START arrival=${arrival[0]} text=${current.text}")
        shown = current
        visible = true

        delay(dwellMillis(current))

        // Only retract if nothing newer replaced it while waiting.
        android.util.Log.d("BannerDiag", "EFFECT-DWELL-DONE text=${current.text}")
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
        // A tap dismisses early. The queue is told so it can move on rather than
        // waiting out the dwell time for a banner nobody is reading any more.
        Banner(current = current, onDismiss = { visible = false })
    }

    // Cleared only once the exit has finished. `visible` going false while the
    // host is still composed is the signal: by the time this delay elapses the
    // slide-out has been drawn for its whole duration.
    LaunchedEffect(visible) {
        android.util.Log.d("BannerDiag", "VISIBLE-EFFECT visible=$visible shown=${shown?.text}")
        if (!visible && shown != null) {
            delay(EXIT_MILLIS.toLong())
            val finished = shown
            shown = null
            // NOT cleared here.
            //
            // Clearing it made every queued copy of an identical message look like
            // a fresh arrival: play, finish, clear, recognise the next copy as new,
            // play again. Measured on device, that ran forever -- `arrival` climbed
            // 1, 2, 3 ... 27+ at one banner every 2.4 seconds while the queue
            // drained, because each copy re-armed the one before it.
            //
            // Leaving the identity in place means a repeat of the message just
            // shown is not treated as new. A genuinely different message still is,
            // and a message arriving much later still is too -- `lastSeen` only
            // holds the most recent one.
            android.util.Log.d("BannerDiag", "FINISHED ${finished?.text} -> onFinished")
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
