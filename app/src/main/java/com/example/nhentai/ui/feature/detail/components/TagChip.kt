package com.example.nhentai.ui.feature.detail.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.nhentai.domain.model.Tag
import com.example.nhentai.domain.model.TagKind

/**
 * A single tag pill, tinted by kind so artists and parodies stand out from the
 * long tail of descriptive tags.
 */
@Composable
fun TagChip(
    tag: Tag,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Text(
        text = tag.name,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(tag.type.chipColor())
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

private fun TagKind.chipColor(): Color = when (this) {
    TagKind.ARTIST, TagKind.GROUP -> Color(0x33ED2553)
    TagKind.PARODY, TagKind.CHARACTER -> Color(0x33673AB7)
    TagKind.CATEGORY, TagKind.LANGUAGE -> Color(0x33007A6E)
    TagKind.TAG, TagKind.UNKNOWN -> Color(0x1F888888)
}
