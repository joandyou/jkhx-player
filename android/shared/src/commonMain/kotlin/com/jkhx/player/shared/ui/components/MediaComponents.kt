package com.jkhx.player.shared.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jkhx.player.core.model.MovieItem
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme

@Composable
fun PosterCard(
    item: MovieItem,
    referer: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors
    val imageUrl = item.posterUrl?.takeIf { it.isNotBlank() } ?: item.thumbUrl

    Column(
        modifier = modifier
            .width(dimens.cardWidthMobile)
            .clip(ShapeTokens.Card)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(ShapeTokens.Card)
                .border(1.dp, semantic.cardBorder, ShapeTokens.Card)
        ) {
            JkhxAsyncImage(
                url = imageUrl,
                contentDescription = item.name,
                modifier = Modifier.fillMaxSize(),
                referer = referer
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                        )
                    )
            )

            val topLeftBadge = item.episodeCurrent?.takeIf { it.isNotBlank() } ?: item.quality?.takeIf { it.isNotBlank() }
            if (!topLeftBadge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(dimens.space6)
                        .clip(ShapeTokens.Badge)
                        .background(semantic.badgeDark)
                        .padding(horizontal = dimens.space6, vertical = dimens.space2)
                ) {
                    Text(
                        text = topLeftBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            item.rating?.takeIf { it > 0.0 }?.let { rating ->
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(dimens.space6)
                        .clip(ShapeTokens.Badge)
                        .background(semantic.badgeDark)
                        .padding(horizontal = dimens.space4, vertical = dimens.space2),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = semantic.ratingStar,
                        modifier = Modifier.size(10.dp)
                    )
                    Text(
                        text = ((rating * 10).toInt() / 10.0).toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(dimens.space6))

        Text(
            text = item.name,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        val metaText = listOfNotNull(
            item.year?.takeIf { it > 0 }?.toString(),
            item.language?.takeIf { it.isNotBlank() }
        ).joinToString(" • ")

        if (metaText.isNotBlank()) {
            Text(
                text = metaText,
                style = MaterialTheme.typography.labelMedium,
                color = semantic.subText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    actionText: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val dimens = SharedAppTheme.dimens
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = dimens.space16),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!actionText.isNullOrBlank() && onActionClick != null) {
            TextButton(onClick = onActionClick) {
                Text(
                    text = actionText,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun SkeletonRow(modifier: Modifier = Modifier) {
    val dimens = SharedAppTheme.dimens
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = dimens.space16),
        horizontalArrangement = Arrangement.spacedBy(dimens.space12)
    ) {
        items(5) {
            Column(modifier = Modifier.width(dimens.cardWidthMobile)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2f / 3f)
                        .clip(ShapeTokens.Card)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
                Spacer(modifier = Modifier.height(dimens.space8))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.8f)
                        .height(14.dp)
                        .clip(ShapeTokens.Badge)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
            }
        }
    }
}

@Composable
fun EmptyStateCard(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = dimens.space16),
        shape = ShapeTokens.Card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(dimens.space20),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(dimens.space8)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = semantic.subText
            )
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Spacer(modifier = Modifier.height(dimens.space4))
                Button(onClick = onAction, shape = ShapeTokens.Button) {
                    Text(actionLabel)
                }
            }
        }
    }
}
