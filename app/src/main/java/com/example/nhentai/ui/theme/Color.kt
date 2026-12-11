package com.example.nhentai.ui.theme

import androidx.compose.ui.graphics.Color

// Light
val PinkPrimary = Color(0xFFED2553)
val PinkOnPrimary = Color(0xFFFFFFFF)
val PinkContainer = Color(0xFFFFD9E0)
val PinkOnContainer = Color(0xFF3F0016)

// Dark
val PinkPrimaryDark = Color(0xFFFFB1C1)
val PinkOnPrimaryDark = Color(0xFF660024)
val PinkContainerDark = Color(0xFF8E0035)
val PinkOnContainerDark = Color(0xFFFFD9E0)

val NeutralSurfaceLight = Color(0xFFFFFBFF)
val NeutralSurfaceDark = Color(0xFF000000)

/**
 * Error colours.
 *
 * Fixed rather than derived from the accent: an error tinted with the user's
 * chosen colour would stop reading as an error. These are Material's defaults.
 */
val ErrorRed = Color(0xFFB3261E)
val ErrorRedDark = Color(0xFFF2B8B5)

/**
 * The colour the app ships with, before the user picks anything.
 *
 * Matches [PinkPrimary]'s hue so a fresh install looks the way it always has.
 */
val DefaultAccent = Color(0xFFED2553)
