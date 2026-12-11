package com.example.nhentai.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/**
 * Builds a full Material colour scheme from one accent colour.
 *
 * # Why one colour and not three
 *
 * Material's components assume a *scheme*: text sits on a background, icons sit on
 * surfaces, and buttons pick a content colour that is guaranteed to contrast with
 * their container. Letting background, text and icons be chosen independently
 * breaks that contract -- the first combination of white text on a light
 * background makes the app unusable, and the app has no way to refuse it.
 *
 * So the user picks the colour they care about, and everything else is derived from
 * it with the contrast relationships intact.
 *
 * # How it derives
 *
 * Each role is placed by **luminance**, not by saturation. A tint is mixed toward
 * white or black until it lands in the luminance band that role needs, which is the
 * same idea as Material's tonal palette: hue in, tone out. That keeps a pale yellow
 * accent and a deep navy accent equally readable, which a naive lightness offset
 * does not.
 */
object AccentPalette {

    /**
     * Luminance bands each role is placed in.
     *
     * Light theme inverts the dark theme's bands: what is dark in one is light in
     * the other. Derived once here rather than duplicated per theme.
     */
    private object Light {
        const val PRIMARY = 0.28f
        const val ON_PRIMARY = 0.98f

        /**
         * A *container* is the lighter half of an accent pair: the fill beside the
         * saturated `primary`, meant to hold [ON_CONTAINER] text.
         *
         * This used to be 0.88f, which is where the bug was: 0.88 is not a light
         * fill, it is the *accent itself* at near-full lightness -- and it was
         * paired with [ON_CONTAINER] at 0.20, a dark tone of the same hue. A
         * container banner therefore drew dark text on a light fill and the two
         * landed about 0.4 luminance apart with the same chroma, so "Title copied"
         * in an accent-tinted banner looked like text in the background colour.
         *
         * Both moved together to keep the pair on Material's tonal ladder: the
         * container into the 0.9s and the text up into the 0.2s, which is where
         * `primaryContainer`/`onPrimaryContainer` sit in every stock scheme.
         */
        const val CONTAINER = 0.92f
        const val ON_CONTAINER = 0.15f
        const val SURFACE = 0.985f
        const val ON_SURFACE = 0.12f
    }

    private object Dark {
        const val PRIMARY = 0.75f
        const val ON_PRIMARY = 0.15f

        /**
         * The dark half of the pair: a deep fill for light text.
         *
         * 0.32f paired with an `on` at 0.92 was the mirror image of the light
         * problem -- a fill barely darker than its text -- so this moved down and
         * its text moved up, same as the light band.
         */
        const val CONTAINER = 0.22f
        const val ON_CONTAINER = 0.95f
        const val SURFACE = 0.09f
        const val ON_SURFACE = 0.93f
    }

    /** Builds the light scheme for [accent]. */
    fun light(accent: Color, neutralSurface: Boolean): ColorScheme {
        val primary = tone(accent, Light.PRIMARY)
        val surface = if (neutralSurface) {
            NeutralSurfaceLight
        } else {
            tinted(accent, Light.SURFACE)
        }

        return lightColorScheme(
            primary = primary,
            onPrimary = tone(accent, Light.ON_PRIMARY),
            primaryContainer = tone(accent, Light.CONTAINER),
            onPrimaryContainer = tone(accent, Light.ON_CONTAINER),
            secondary = tone(accent, Light.PRIMARY + 0.06f),
            onSecondary = tone(accent, Light.ON_PRIMARY),
            secondaryContainer = tone(accent, Light.CONTAINER + 0.04f),
            onSecondaryContainer = tone(accent, Light.ON_CONTAINER),
            tertiary = tone(accent, Light.PRIMARY + 0.12f),
            surface = surface,
            onSurface = tone(accent, Light.ON_SURFACE),
            surfaceVariant = tone(accent, 0.93f),
            onSurfaceVariant = tone(accent, 0.32f),
            surfaceContainer = tinted(accent, 0.94f),
            surfaceContainerHigh = tinted(accent, 0.91f),
            surfaceContainerLow = tinted(accent, 0.97f),
            background = surface,
            onBackground = tone(accent, Light.ON_SURFACE),
            outline = tone(accent, 0.55f),
            outlineVariant = tone(accent, 0.82f),
            // Fixed by convention rather than derived: an error that reads as the
            // accent colour would not read as an error.
            error = ErrorRed,
            onError = Color.White,
        )
    }

    /** Builds the dark scheme for [accent]. */
    fun dark(accent: Color, neutralSurface: Boolean): ColorScheme {
        val primary = tone(accent, Dark.PRIMARY)
        val surface = if (neutralSurface) {
            Color(0xFF000000)
        } else {
            tinted(accent, Dark.SURFACE)
        }
        val background = if (neutralSurface) Color(0xFF000000) else surface
        val surfaceDim = if (neutralSurface) Color(0xFF000000) else Color.Unspecified
        val surfaceContainerLowest = if (neutralSurface) Color(0xFF000000) else Color.Unspecified
        val surfaceContainerLow = if (neutralSurface) Color(0xFF060606) else tinted(accent, 0.11f)
        val surfaceContainer = if (neutralSurface) Color(0xFF0C0C0C) else tinted(accent, 0.14f)
        val surfaceContainerHigh = if (neutralSurface) Color(0xFF141414) else tinted(accent, 0.18f)
        val surfaceContainerHighest = if (neutralSurface) Color(0xFF1C1C1C) else Color.Unspecified
        val surfaceVariant = if (neutralSurface) Color(0xFF1E1E1E) else tone(accent, 0.22f)
        val outlineVariant = if (neutralSurface) Color(0xFF323232) else tone(accent, 0.30f)

        return darkColorScheme(
            primary = primary,
            onPrimary = tone(accent, Dark.ON_PRIMARY),
            primaryContainer = tone(accent, Dark.CONTAINER),
            onPrimaryContainer = tone(accent, Dark.ON_CONTAINER),
            secondary = tone(accent, Dark.PRIMARY - 0.06f),
            onSecondary = tone(accent, Dark.ON_PRIMARY),
            secondaryContainer = tone(accent, Dark.CONTAINER - 0.04f),
            onSecondaryContainer = tone(accent, Dark.ON_CONTAINER),
            tertiary = tone(accent, Dark.PRIMARY - 0.12f),
            surface = surface,
            onSurface = tone(accent, Dark.ON_SURFACE),
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = tone(accent, Dark.ON_SURFACE),
            surfaceContainerLowest = surfaceContainerLowest,
            surfaceContainerLow = surfaceContainerLow,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHighest,
            surfaceDim = surfaceDim,
            background = background,
            onBackground = tone(accent, Dark.ON_SURFACE),
            outline = tone(accent, 0.55f),
            outlineVariant = outlineVariant,
            error = ErrorRedDark,
            onError = Color(0xFF3F0000),
        )
    }

    /**
     * Mixes [base] toward white or black until its luminance is [target].
     *
     * Direction is chosen from whether the base is already darker or lighter than
     * the target, so the hue survives: a pale colour is darkened by adding black,
     * which keeps it recognisable, rather than by desaturating it, which greys it.
     */
    private fun tone(base: Color, target: Float): Color {
        val current = base.luminance()
        if (kotlin.math.abs(current - target) < EPSILON) return base

        val toward = if (current > target) Color.Black else Color.White

        // Binary search the mix rather than computing it: `lerp` works in sRGB and
        // luminance is non-linear in it, so an arithmetic guess lands noticeably
        // off for saturated hues.
        var low = 0f
        var high = 1f
        var result = base
        repeat(SEARCH_STEPS) {
            val mid = (low + high) / 2f
            result = lerp(base, toward, mid)
            val l = result.luminance()
            if (kotlin.math.abs(l - target) < EPSILON) return result

            // `luminance()` rises with the mix when lerping toward white and falls
            // when lerping toward black; comparing against the target handles both.
            if (l < target) low = mid else high = mid
        }
        return result
    }

    /**
     * A surface tint: the accent's hue at almost no saturation.
     *
     * Built by placing the accent at [target] luminance and then pulling most of
     * the way toward pure white (on light surfaces) or pure black (on dark ones).
     * Only a trace of the hue survives, which is the point: a surface carries every
     * screen, so a strong tint there would make the accent stop reading as one.
     */
    private fun tinted(base: Color, target: Float): Color {
        val placed = tone(base, target)
        val flattened = if (target > 0.5f) Color.White else Color.Black
        return lerp(placed, flattened, TINT_STRENGTH)
    }

    private const val EPSILON = 0.004f
    private const val SEARCH_STEPS = 12

    /** How much of the pure white or black is mixed into a surface tint. */
    private const val TINT_STRENGTH = 0.35f
}
