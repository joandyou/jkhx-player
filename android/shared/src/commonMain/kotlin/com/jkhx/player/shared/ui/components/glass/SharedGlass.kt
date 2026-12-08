package com.jkhx.player.shared.ui.components.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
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
    if (items.isEmpty()) return

    val barShape = remember { RoundedCornerShape(32.dp) }
    val accentColor = MaterialTheme.colorScheme.primary
    val surfaceColor = MaterialTheme.colorScheme.surface
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
    val pillFillBrush = remember(accentColor) {
        Brush.verticalGradient(
            listOf(
                accentColor.copy(alpha = 0.28f),
                accentColor.copy(alpha = 0.11f),
            ),
        )
    }
    val pillRimBrush = remember(accentColor) {
        Brush.verticalGradient(
            listOf(
                accentColor.copy(alpha = 0.68f),
                accentColor.copy(alpha = 0.18f),
            ),
        )
    }

    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val selectedIndex = items.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val visualSelectedIndex = sharedVisualNavIndex(selectedIndex, items.size, isRtl)
    val motion = remember(items.size, isRtl) { SharedJellyMotion(visualSelectedIndex, items.size) }
    val currentItems by rememberUpdatedState(items)
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentIsRtl by rememberUpdatedState(isRtl)
    val density = LocalDensity.current

    SideEffect {
        if (SharedJellySelectionSource.lastDragCommit == visualSelectedIndex) {
            motion.snap(visualSelectedIndex)
            SharedJellySelectionSource.lastDragCommit = null
        }
    }
    LaunchedEffect(visualSelectedIndex, items.size) {
        if (SharedJellySelectionSource.lastDragCommit == visualSelectedIndex) {
            motion.snap(visualSelectedIndex)
            SharedJellySelectionSource.lastDragCommit = null
        } else {
            motion.select(visualSelectedIndex)
        }
    }
    LaunchedEffect(motion.running) {
        if (!motion.running) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (motion.running) {
            withFrameNanos { now ->
                motion.advance((now - previous) / 1_000_000_000.0)
                previous = now
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .height(64.dp)
                .onSizeChanged {
                    motion.resize(it.width / density.density, it.height / density.density, items.size)
                }
                .pointerInput(motion, density, items.size, isRtl) {
                    detectSharedJellyTabGestures(
                        motion = motion,
                        density = density.density,
                        itemCount = { currentItems.size },
                        selectedIndex = { currentSelectedIndex },
                        isRtl = { currentIsRtl },
                        onSelectIndex = { idx ->
                            currentItems.getOrNull(idx)?.let { currentOnSelect(it.first) }
                        },
                    )
                },
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        val f = motion.frame
                        scaleX = f.trackScale
                        scaleY = f.trackScale
                    }
                    .graphicsLayer {
                        val f = motion.frame
                        transformOrigin = TransformOrigin(
                            if (size.width > 0f) f.originX * density.density / size.width else 0.5f,
                            0.5f,
                        )
                        scaleX = f.trackScaleX
                        translationY = f.trackOffsetY * density.density
                    }
                    .graphicsLayer {
                        translationX = motion.frame.panelOffset * density.density
                    },
            ) {
                // 1. Nền kính nổi + ánh sáng glow bám theo điểm chạm
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .jkhxGlassSurface(
                            shape = barShape,
                            tint = surfaceColor.copy(alpha = 0.72f),
                            elevation = 16.dp,
                        )
                        .drawWithContent {
                            drawContent()
                            val outline = barShape.createOutline(size, layoutDirection, this)
                            clipPath(Path().apply { addOutline(outline) }) {
                                drawSharedJellyGlow(motion.frame, accentColor)
                            }
                        },
                )

                // 2. Lớp Tab không được chọn (khoét rỗng tại vị trí viên thạch)
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .drawWithContent {
                            clipPath(sharedJellyPillPath(motion.frame, items.size), ClipOp.Difference) {
                                this@drawWithContent.drawContent()
                            }
                        },
                ) {
                    SharedJellyTabRow(
                        items = items,
                        active = false,
                        accentColor = accentColor,
                        inactiveColor = inactiveColor,
                        contentScale = 1f,
                        onSelect = onSelect,
                        modifier = Modifier.matchParentSize(),
                    )
                }

                // 3. Lớp Viên Thạch (Jelly Pill) + Tab nổi màu accent cắt đúng trong viên thạch
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clearAndSetSemantics {}
                        .drawWithContent {
                            val pillPath = sharedJellyPillPath(motion.frame, items.size)
                            clipPath(pillPath) {
                                drawRect(color = surfaceColor.copy(alpha = 0.42f))
                                drawRect(brush = pillFillBrush)
                                drawSharedJellyGlow(motion.frame, accentColor)
                                this@drawWithContent.drawContent()
                            }
                            drawPath(
                                path = pillPath,
                                brush = pillRimBrush,
                                style = Stroke(width = 1.dp.toPx()),
                            )
                        },
                ) {
                    SharedJellyTabRow(
                        items = items,
                        active = true,
                        accentColor = accentColor,
                        inactiveColor = inactiveColor,
                        contentScale = motion.frame.contentScale,
                        onSelect = null,
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun <T> SharedJellyTabRow(
    items: List<Triple<T, String, ImageVector>>,
    active: Boolean,
    accentColor: Color,
    inactiveColor: Color,
    contentScale: Float,
    onSelect: ((T) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val itemPillShape = remember { RoundedCornerShape(24.dp) }
    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 6.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { (tab, label, icon) ->
            val tint = if (active) accentColor else inactiveColor
            val itemModifier = if (onSelect != null) {
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(itemPillShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSelect(tab) }
            } else {
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
            }

            Box(
                modifier = itemModifier,
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier.graphicsLayer {
                        val s = if (active) contentScale * 1.06f else 1f
                        scaleX = s
                        scaleY = s
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = if (onSelect != null) label else null,
                        tint = tint,
                        modifier = Modifier.size(21.dp),
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
