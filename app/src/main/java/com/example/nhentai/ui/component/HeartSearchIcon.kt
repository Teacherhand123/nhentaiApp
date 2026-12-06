package com.example.nhentai.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/**
 * A solid heart with a magnifier cut out of it.
 *
 * # Why this is drawn rather than imported
 *
 * Material's icon set has a heart and a magnifier and no way to combine them, and
 * the two obvious substitutes both read wrong on this screen. A plain magnifier is
 * what every other screen uses for "search", so it says nothing about *what* is
 * being searched. A plain heart is the favourites tab's own glyph, so a button
 * carrying it looks like a second, smaller version of the thing that opened the
 * screen. Here the heart is the subject and the lens is the verb, so both belong in
 * one glyph.
 *
 * # How the cut-out works
 *
 * The heart is filled, then the lens and its handle are drawn with
 * [BlendMode.Clear], which erases rather than paints. That only affects this
 * composable's own layer, so [CompositingStrategy.Offscreen] is what keeps the
 * erasing from punching a hole through whatever is behind the button.
 *
 * The alternative -- drawing the heart as an outline and the lens on top -- gives a
 * hollow heart whose interior is the button surface, which is the look this exists
 * to avoid: the heart has to read as a solid object with a hole in it, not as a
 * stroke around a hole.
 *
 * # Coordinates
 *
 * Everything is laid out in the 24-unit viewport Material's own icons use, then
 * scaled to whatever size the caller asks for, so the numbers below can be compared
 * against a real icon's rather than guessed at one device density.
 *
 * @param tint Colour of the heart. The cut-out is transparent, showing the button
 *   surface through it.
 */
@Composable
fun HeartSearchIcon(
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    // Built once, not per frame: the path is static geometry, and rebuilding it
    // inside `onDraw` would allocate on every draw pass.
    val heart = remember { heartPath() }

    Canvas(
        modifier = modifier
            // Offscreen so `BlendMode.Clear` erases only within this icon. Without
            // it the lens would cut through the button's surface and the grid behind
            // it, because Clear writes to whatever target the draw lands on.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            // On the drawing node rather than on a wrapper: `clickable` merges its
            // descendants' semantics, so a description set here is what the
            // accessibility service reads for the button. Setting it on a sibling
            // layer produced an undescribed button -- see `RoundActionButton`.
            .semantics {
                contentDescription?.let { this.contentDescription = it }
            },
    ) {
        val factor = size.minDimension / VIEWPORT
        if (factor <= 0f) return@Canvas

        scale(scale = factor, pivot = Offset.Zero) {
            drawPath(path = heart, color = tint)

            // The lens, then the handle, erased out of the fill. Round cap so the
            // two read as one instrument rather than a circle beside a line.
            drawCircle(
                color = Color.Black,
                radius = LENS_RADIUS,
                center = Offset(LENS_X, LENS_Y),
                style = Stroke(width = STROKE_WIDTH),
                blendMode = BlendMode.Clear,
            )
            drawLine(
                color = Color.Black,
                start = Offset(HANDLE_START_X, HANDLE_START_Y),
                end = Offset(HANDLE_END_X, HANDLE_END_Y),
                strokeWidth = STROKE_WIDTH,
                cap = StrokeCap.Round,
                blendMode = BlendMode.Clear,
            )
        }
    }
}

/**
 * Material's `favorite` glyph, as a path.
 *
 * Copied from the vector rather than approximated. This sits on the same screen as
 * [androidx.compose.material.icons.filled.Favorite] -- the per-card toggle draws
 * one two lines below -- and a heart of a slightly different curvature would read
 * as a different icon rather than as the same one at another size.
 */
private fun heartPath(): Path = Path().apply {
    moveTo(12f, 21.35f)
    lineTo(10.55f, 20.03f)
    cubicTo(5.4f, 15.36f, 2f, 12.28f, 2f, 8.5f)
    cubicTo(2f, 5.42f, 4.42f, 3f, 7.5f, 3f)
    cubicTo(9.24f, 3f, 10.91f, 3.81f, 12f, 5.09f)
    cubicTo(13.09f, 3.81f, 14.76f, 3f, 16.5f, 3f)
    cubicTo(19.58f, 3f, 22f, 5.42f, 22f, 8.5f)
    cubicTo(22f, 12.28f, 18.6f, 15.36f, 13.45f, 20.04f)
    close()
}

/** Material's icon viewport, so the numbers below read like a real icon's. */
private const val VIEWPORT = 24f

/**
 * The lens, sized and placed against the heart's interior.
 *
 * The heart's lower-right boundary at `y = 16.4` is around `x = 17.1`, which is why
 * the handle stops short of it: a cut-out running past the fill simply erases
 * transparent pixels, and the visible handle would appear to end wherever the heart
 * happened to stop rather than where the stroke was drawn.
 */
private const val LENS_X = 11.9f
private const val LENS_Y = 11.7f
private const val LENS_RADIUS = 3.7f

private const val HANDLE_START_X = 14.6f
private const val HANDLE_START_Y = 14.4f
private const val HANDLE_END_X = 16.3f
private const val HANDLE_END_Y = 16.1f

/**
 * Stroke width of the cut-out, in viewport units.
 *
 * Chunky on purpose: the icon renders at 22dp, so a hairline at icon scale becomes a
 * smudge once display density is applied, and the lens has to survive being drawn
 * the size of a fingernail.
 */
private const val STROKE_WIDTH = 2f
