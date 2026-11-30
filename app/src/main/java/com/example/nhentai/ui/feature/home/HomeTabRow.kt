package com.example.nhentai.ui.feature.home

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Latest / Popular switch.
 *
 * The segmented buttons are drawn without their own container background so the
 * only visible surface is the pill provided by the caller. By default each button
 * paints `surfaceVariant` behind itself, which on top of the pill produced a
 * visibly smaller inner rectangle — the "background is bigger than the pill"
 * effect.
 */
@Composable
fun HomeTabRow(
    selected: HomeTab,
    onSelect: (HomeTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = HomeTab.entries

    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        tabs.forEachIndexed { index, tab ->
            val isSelected = selected == tab

            SegmentedButton(
                selected = isSelected,
                onClick = { onSelect(tab) },
                shape = CircleShape,
                colors = SegmentedButtonDefaults.colors(
                    // Transparent container: the pill behind it is the background.
                    inactiveContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                    inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    activeContainerColor = MaterialTheme.colorScheme.primary,
                    activeContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                // No border on either state; the filled indicator is the only
                // affordance, keeping the pill outline clean.
                border = SegmentedButtonDefaults.borderStroke(
                    width = 0.dp,
                    color = androidx.compose.ui.graphics.Color.Transparent,
                ),
                icon = {},
                label = {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                },
            )
        }
    }
}
