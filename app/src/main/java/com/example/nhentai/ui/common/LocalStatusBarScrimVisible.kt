package com.example.nhentai.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf

/**
 * Whether [StatusBarScrim] should be drawn right now.
 *
 * # Why the flag cannot simply be provided downwards
 *
 * The obvious shape -- a destination providing `false` for its own subtree -- does
 * not work here, and it is worth recording why, because it looks like it should.
 *
 * The scrim is drawn at the root so that every screen gets it without repeating
 * it. The reader, which needs to remove it, is *not* the scrim's parent: both are
 * siblings inside the root `Box`. A composition local flows down a subtree only,
 * so a value provided inside the reader's destination is invisible to a sibling
 * drawn above it.
 *
 * So the holder is provided at the root and the reader *writes* to it. Reading it
 * at the root is then a snapshot read of a mutable state, which is what makes the
 * scrim recompose when the reader's immersive mode changes.
 *
 * # Why the writer is scoped rather than a bare flag
 *
 * [HiddenWhileComposed] releases the claim when the reader leaves. A flag set on
 * entry and cleared on exit by hand would be one early return away from never
 * being cleared, and the symptom -- no scrim anywhere in the app, so the clock
 * sits on raw artwork -- is subtle enough to go unnoticed for a long time.
 */
@Stable
class StatusBarScrimState {

    private var hidden by mutableStateOf(false)

    /** True unless some composed destination has claimed the scrim away. */
    val visible: Boolean get() = !hidden

    /** Claims the scrim for as long as this composable is alive. */
    @Composable
    fun HiddenWhileComposed() {
        DisposableEffect(Unit) {
            hidden = true
            onDispose { hidden = false }
        }
    }
}

/**
 * The root's scrim state. Set once in [com.example.nhentai.ui.NhentaiApp], above
 * the navigation graph, and read by the scrim itself.
 */
val LocalStatusBarScrimState = compositionLocalOf { StatusBarScrimState() }
