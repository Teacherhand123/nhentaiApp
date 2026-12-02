package com.example.nhentai.ui.feature.settings.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.example.nhentai.ui.navigation.ChromeVisibility

/**
 * A settings sub-screen, laid out like Home.
 *
 * Same framework as the feed: no app bar, content scrolling up under the status bar,
 * and a heading that scrolls with the content instead of sitting in a fixed strip.
 * The bottom bar is absent because this is a destination above the tabs -- it is
 * pushed from the settings list, and the gesture or the system back takes the user
 * back to that list.
 *
 * There is deliberately no back button in a corner. The system gesture is the way
 * back, the same as on every other pushed screen, and a floating arrow in a corner
 * competed with the heading for the same space while saying nothing the gesture does
 * not already say.
 */
@Composable
fun SettingsDetailScaffold(
    title: String,
    modifier: Modifier = Modifier,
    chrome: ChromeVisibility,
    /**
     * Where the sections report what a clear or a sign-out just did.
     *
     * Null means the frame makes its own. A caller passing one owns it, which is
     * what lets an effect launched in the section's own scope reach a host that is
     * not inside the scrolling content -- a host down there would be clipped by the
     * scroll it sits in.
     */
    snackbarHostState: SnackbarHostState? = null,
    content: @Composable () -> Unit,
) {
    val hostState = snackbarHostState ?: remember { SnackbarHostState() }
    val density = LocalDensity.current
    val scrollState = rememberScrollState()

    // Status-bar height in dp, applied as padding rather than as an inset modifier:
    // it is combined with the content's own spacing, which a modifier cannot express.
    val statusBarInset = with(density) {
        WindowInsets.statusBars.getTop(density).toDp()
    }

    // The shared chrome instance is reset on entry rather than driven by this
    // screen's scroll.
    //
    // Everything that reads it -- the bottom bar's fade, Home's corner buttons -- is
    // off screen here, and this screen has no bottom bar of its own to move. Resetting
    // is what stops the previous screen's half-hidden state from being inherited by
    // whatever is shown next.
    LaunchedEffect(chrome) { chrome.reset() }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(top = statusBarInset + 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // The section's name, as the one heading on the screen. The bodies below
            // deliberately do not repeat it in a `SettingsSection` title of their
            // own -- two headings stacked read as a hierarchy that is not there.
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 16.dp),
            )

            content()
        }

        // Above the scroll, so a message is not clipped by it and does not move as
        // the content underneath does.
        SnackbarHost(
            hostState = hostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}
