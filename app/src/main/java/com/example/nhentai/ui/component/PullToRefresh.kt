package com.example.nhentai.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * Pull-to-refresh, applied uniformly by the three list screens.
 *
 * # Why a wrapper rather than `PullToRefreshBox` at each call site
 *
 * The three screens that use this differ in what they load but not in what the
 * gesture should do or look like, and `PullToRefreshBox` takes several parameters
 * that must agree: an `isRefreshing` flag, a state, and an indicator. Getting any
 * of them subtly different on one screen makes the same gesture behave differently
 * depending on which tab it happens on -- the kind of drift this codebase
 * consolidates elsewhere (see `RoundActionButton`, `PageBar`).
 *
 * # Why it fills the size
 *
 * `PullToRefreshBox` measures its indicator against its own bounds and needs a
 * child that reports a height; a content that wrapped would leave the indicator
 * anchored to the wrong edge. `fillMaxSize` makes the scroll container responsible
 * for its own measurement, which is what the `LazyGrid`s below already do.
 *
 * # When the gesture is unavailable
 *
 * [onRefresh] is called only when [enabled] is true, and nothing is drawn to say
 * so. The screens that disable it do so because there is genuinely nothing to
 * refresh -- signed out, for instance -- and a greyed-out indicator over an empty
 * screen would be a control that explains nothing.
 */
@Composable
fun PullToRefresh(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val state = rememberPullToRefreshState()

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { if (enabled) onRefresh() },
        modifier = modifier.fillMaxSize(),
        state = state,
        indicator = {
            // The stock indicator, but only while the gesture is usable. Left to
            // the default so it stays aligned with Material's own metrics and picks
            // up the themed container rather than a hand-picked colour.
            if (enabled) {
                PullToRefreshDefaults.Indicator(
                    state = state,
                    isRefreshing = isRefreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            content()
        }
    }
}
