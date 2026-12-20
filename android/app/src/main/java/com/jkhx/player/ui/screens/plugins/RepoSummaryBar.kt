package com.jkhx.player.ui.screens.plugins

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Thanh thống kê kho tiện ích mở rộng (mô phỏng CloudStream Extension Summary Bar),
 * dùng chung cho cả 3 kho: Plugins JSNG, Stremio Addons và CloudStream (.cs3).
 */
@Composable
fun RepoSummaryBar(
    title: String,
    primaryLabel: String,
    primaryCount: Int,
    secondaryLabel: String,
    secondaryCount: Int,
    tertiaryLabel: String,
    tertiaryCount: Int,
    modifier: Modifier = Modifier,
    includeTertiaryInProgress: Boolean = true,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    secondaryColor: Color = Color(0xFF3B82F6),
    tertiaryColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
) {
    val barTertiary = if (includeTertiaryInProgress) tertiaryCount else 0
    val total = (primaryCount + secondaryCount + barTertiary).coerceAtLeast(1)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Thanh tiến trình phân đoạn theo tỷ lệ
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(tertiaryColor)
            ) {
                if (primaryCount > 0) {
                    Box(
                        modifier = Modifier
                            .weight(primaryCount.toFloat() / total.toFloat())
                            .fillMaxHeight()
                            .background(primaryColor)
                    )
                }
                if (secondaryCount > 0) {
                    Box(
                        modifier = Modifier
                            .weight(secondaryCount.toFloat() / total.toFloat())
                            .fillMaxHeight()
                            .background(secondaryColor)
                    )
                }
                if (barTertiary > 0) {
                    Box(
                        modifier = Modifier
                            .weight(barTertiary.toFloat() / total.toFloat())
                            .fillMaxHeight()
                            .background(Color.Transparent)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Hàng chú thích chấm màu
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SummaryLegendItem(
                    color = primaryColor,
                    text = "$primaryLabel: $primaryCount",
                    modifier = Modifier.weight(1f, fill = false)
                )
                SummaryLegendItem(
                    color = secondaryColor,
                    text = "$secondaryLabel: $secondaryCount",
                    modifier = Modifier.weight(1f, fill = false)
                )
                SummaryLegendItem(
                    color = tertiaryColor.copy(alpha = 0.75f),
                    text = "$tertiaryLabel: $tertiaryCount",
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }
    }
}

@Composable
private fun SummaryLegendItem(
    color: Color,
    text: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = text,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
