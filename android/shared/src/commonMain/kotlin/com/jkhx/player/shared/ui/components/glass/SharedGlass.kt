package com.jkhx.player.shared.ui.components.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val LocalGlassUiEnabled = staticCompositionLocalOf { true }

private val GlassRimBrush = Brush.linearGradient(
    0.0f to Color.White.copy(alpha = 0.36f),
    0.5f to Color.White.copy(alpha = 0.10f),
    1.0f to Color.White.copy(alpha = 0.24f),
    start = Offset(0f, 0f),
    end = Offset(320f, 320f)
)

private val PlayerGlassTint = Color(0xFF14171E).copy(alpha = 0.62f)

@Composable
fun Modifier.jkhxGlassSurface(
    shape: Shape,
    tint: Color? = null,
    elevation: Dp = 8.dp,
    rimWidth: Dp = 0.85.dp
): Modifier {
    val enabled = LocalGlassUiEnabled.current
    val baseColor = tint ?: MaterialTheme.colorScheme.surface.copy(alpha = if (enabled) 0.78f else 1f)
    return if (enabled) {
        this
            .shadow(elevation = elevation, shape = shape, spotColor = Color.Black.copy(alpha = 0.45f))
            .clip(shape)
            .background(baseColor)
            .border(rimWidth, GlassRimBrush, shape)
    } else {
        this
            .clip(shape)
            .background(baseColor)
    }
}

@Composable
fun Modifier.jkhxPlayerGlass(
    shape: Shape,
    elevation: Dp = 6.dp
): Modifier {
    val enabled = LocalGlassUiEnabled.current
    return if (enabled) {
        this
            .shadow(elevation = elevation, shape = shape, spotColor = Color.Black.copy(alpha = 0.55f))
            .clip(shape)
            .background(PlayerGlassTint)
            .border(0.85.dp, GlassRimBrush, shape)
    } else {
        this
            .clip(shape)
            .background(Color(0xCC0F1115))
    }
}

@Composable
fun <T> FloatingGlassBottomBar(
    items: List<Triple<T, String, ImageVector>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val pillShape = RoundedCornerShape(28.dp)
    val itemPillShape = RoundedCornerShape(22.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .jkhxGlassSurface(
                    shape = pillShape,
                    tint = MaterialTheme.colorScheme.surface.copy(alpha = 0.68f),
                    elevation = 16.dp
                )
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (tab, label, icon) ->
                val isSelected = tab == selected
                val contentColor = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(itemPillShape)
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            else Color.Transparent
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(tab) }
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = contentColor,
                        modifier = Modifier.size(21.dp)
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
