package com.example.nhentai.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.NavBackStackEntry
import com.example.nhentai.ui.navigation.shared.SharedMotion

/**
 * Shared transition timings and easing for the whole navigation graph.
 *
 * Everything routes through these constants so the app feels like one system
 * rather than a set of screens each animating at its own pace.
 *
 * Durations follow Material 3 motion guidance: exits are shorter than enters so
 * the outgoing surface gets out of the way quickly, and the incoming surface
 * gets the time it needs to settle.
 */
object NavMotion {

    /** Opening a detail screen: unhurried, the cover has to grow into place. */
    const val ENTER_DURATION = 300

    /**
     * Returning from a screen.
     *
     * Longer than it looks like it should be on paper, but a 250ms cross-fade is
     * only a couple of frames at 60fps and reads as an instant cut rather than a
     * transition. 320ms is the shortest duration that still looks like a fade.
     */
    const val POP_DURATION = 320

    /**
     * Decelerate: fast start, gentle landing. Reads as "arriving".
     * Matches Material 3's `emphasized decelerate` curve closely enough for UI motion.
     */
    val decelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /**
     * Accelerate: gentle start, fast exit. Reads as "leaving", and pairs with
     * [decelerate] so a push/pop round trip feels symmetric.
     */
    val accelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
}

/**
 * Detail-screen transition, used for both directions.
 *
 * Push: the detail fades and scales up from 92% while the list slides out and
 * dims slightly — the scale is what makes the cover feel like it grew out of the
 * tapped card instead of a hard cut.
 *
 * Pop: everything cross-fades. No scaling and no sliding, on either surface. A
 * centred scale reads as the page collapsing toward the middle of the display
 * rather than returning to where it came from, and a slide on top of the fade
 * makes two full-screen surfaces move at once, which feels busy.
 */
object DetailTransitions {

    fun enter(): EnterTransition =
        fadeIn(
            animationSpec = tween(
                durationMillis = NavMotion.ENTER_DURATION,
                easing = NavMotion.decelerate,
            ),
        ) + scaleIn(
            initialScale = 0.92f,
            animationSpec = tween(
                durationMillis = NavMotion.ENTER_DURATION,
                easing = NavMotion.decelerate,
            ),
        )

    /**
     * Enter used when a shared cover is expanding from a grid card.
     *
     * Fade only — no whole-screen scale: scaling the destination shifts and shrinks
     * [com.example.nhentai.ui.navigation.shared.HeroCover]'s local coordinate space relative to the unscaled `originBounds`
     * recorded in root coordinates, causing a subtle jump on frame 0.
     */
    fun sharedEnter(): EnterTransition =
        fadeIn(
            animationSpec = tween(
                durationMillis = NavMotion.ENTER_DURATION,
                easing = NavMotion.decelerate,
            ),
        )

    /**
     * Exit used on push. Fade only — no scaling.
     *
     * A `scaleOut` here also runs when the destination is popped, because
     * `exitTransition` is evaluated for both directions and combined with
     * `popExitTransition`. That made the detail screen collapse toward the centre
     * of the display on back, which is what a shared-element transition is
     * supposed to replace. Keeping every exit a plain fade avoids the conflict.
     */
    fun exit(): ExitTransition =
        fadeOut(
            animationSpec = tween(
                durationMillis = NavMotion.ENTER_DURATION,
                easing = NavMotion.accelerate,
            ),
        )

    /**
     * The list underneath, when a detail is pushed on top.
     *
     * It slides a short distance and keeps most of its opacity so the push reads
     * as "layered" rather than "replaced".
     */
    fun exitUnderneath(): ExitTransition =
        slideOutHorizontally(
            targetOffsetX = { fullWidth -> -fullWidth / 8 },
            animationSpec = tween(
                durationMillis = NavMotion.ENTER_DURATION,
                easing = NavMotion.accelerate,
            ),
        ) + fadeOut(
            targetAlpha = 0.75f,
            animationSpec = tween(
                durationMillis = NavMotion.ENTER_DURATION,
                easing = NavMotion.accelerate,
            ),
        )

    /**
     * Pop direction of the detail screen itself: a plain fade, no scaling.
     *
     * Must stay free of any scale, otherwise the screen appears to shrink toward
     * the middle of the display instead of returning to the card it came from.
     */
    fun popExit(): ExitTransition =
        fadeOut(
            animationSpec = tween(
                durationMillis = NavMotion.POP_DURATION,
                easing = NavMotion.accelerate,
            ),
        )

    /**
     * Pop exit used while the shared cover is shrinking back on the root overlay.
     *
     * Clears the detail page slightly faster than [SharedMotion.COLLAPSE] so the
     * target grid card is already visible before the returning cover lands on it.
     */
    fun sharedPopExit(): ExitTransition =
        fadeOut(
            animationSpec = tween(
                durationMillis = SharedMotion.CONTENT_FADE,
                easing = NavMotion.decelerate,
            ),
        )

    /**
     * The list coming back when a detail is popped: plain fade, no slide.
     *
     * The slide was removed because it stacks with the detail screen's fade and
     * reads as whole-page movement. Two simultaneous transforms on full-screen
     * surfaces is what makes a back gesture feel busy rather than calm.
     */
    fun popEnter(): EnterTransition =
        fadeIn(
            animationSpec = tween(
                durationMillis = NavMotion.POP_DURATION,
                easing = FastOutSlowInEasing,
            ),
        )
}

/**
 * Wires [DetailTransitions] into a `composable { }` builder.
 *
 * @param isDetailRoute returns true for the destination that should use the
 *   scale/fade treatment rather than a horizontal slide.
 */
fun AnimatedContentTransitionScope<NavBackStackEntry>.detailEnter(): EnterTransition =
    DetailTransitions.enter()

fun AnimatedContentTransitionScope<NavBackStackEntry>.detailExit(): ExitTransition =
    DetailTransitions.exit()

fun AnimatedContentTransitionScope<NavBackStackEntry>.detailPopEnter(): EnterTransition =
    DetailTransitions.popEnter()

fun AnimatedContentTransitionScope<NavBackStackEntry>.detailPopExit(): ExitTransition =
    DetailTransitions.popExit()

/** Underneath layer, when a detail is pushed or popped. */
fun AnimatedContentTransitionScope<NavBackStackEntry>.underneathExit(): ExitTransition =
    DetailTransitions.exitUnderneath()

fun AnimatedContentTransitionScope<NavBackStackEntry>.underneathEnter(): EnterTransition =
    DetailTransitions.popEnter()

/** Neutral fade for bottom-bar tab switches, which should not slide. */
val tabEnter: EnterTransition = fadeIn(
    animationSpec = tween(durationMillis = 180, easing = NavMotion.decelerate),
)

val tabExit: ExitTransition = fadeOut(
    animationSpec = tween(durationMillis = 150, easing = NavMotion.accelerate),
)

/** Timing constants for the Read FAB circular reveal into and out of the reader. */
object ReaderMotion {
    const val EXPAND = 340
    const val COLLAPSE = 300
}

/**
 * Transitions for opening the reader from the detail screen's Read FAB.
 *
 * The visual expansion and collapse are driven by [readerCircularReveal] on the
 * reader's root surface; these transitions keep both surfaces opaque while the
 * circular mask grows from the button and shrinks back into it.
 */
object ReaderTransitions {
    fun revealEnter(): EnterTransition =
        fadeIn(
            animationSpec = tween(
                durationMillis = ReaderMotion.EXPAND,
                easing = NavMotion.decelerate,
            ),
            initialAlpha = 0.999f,
        )

    fun revealPopExit(): ExitTransition =
        fadeOut(
            animationSpec = tween(
                durationMillis = ReaderMotion.COLLAPSE,
                easing = FastOutSlowInEasing,
            ),
            targetAlpha = 0.999f,
        )

    /** Keeps the detail screen intact underneath while the reader expands outward. */
    fun underneathExit(): ExitTransition =
        fadeOut(
            animationSpec = tween(durationMillis = ReaderMotion.EXPAND),
            targetAlpha = 0.999f,
        )

    /** Keeps the detail screen and Read FAB visible so the reader can collapse into it. */
    fun underneathPopEnter(): EnterTransition =
        fadeIn(
            animationSpec = tween(durationMillis = ReaderMotion.COLLAPSE),
            initialAlpha = 0.999f,
        )
}
