package com.jkhx.player.shared.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.SharedAppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Cờ cấp tiến trình để màn hình Welcome trên iOS / Shared UI chỉ hiển thị 1 lần mỗi phiên mở app,
 * không phát lại khi xoay màn hình hoặc đổi ngôn ngữ/theme.
 */
object SharedWelcomeSessionState {
    var hasShown: Boolean = false
}

@Composable
fun SharedWelcomeOverlay(
    modifier: Modifier = Modifier
) {
    var visible by remember { mutableStateOf(!SharedWelcomeSessionState.hasShown) }
    if (!visible && SharedWelcomeSessionState.hasShown) return

    val strings = LocalAppStrings.current
    val logoScale = remember { Animatable(0.62f) }
    val logoAlpha = remember { Animatable(0f) }
    val glowScale = remember { Animatable(0.55f) }
    val glowAlpha = remember { Animatable(0f) }
    val titleAlpha = remember { Animatable(0f) }
    val titleSpacing = remember { Animatable(1.5f) }
    val taglineAlpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        if (SharedWelcomeSessionState.hasShown) {
            visible = false
            return@LaunchedEffect
        }
        SharedWelcomeSessionState.hasShown = true

        launch {
            logoAlpha.animateTo(1f, animationSpec = tween(420, easing = FastOutSlowInEasing))
        }
        launch {
            logoScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
        }
        launch {
            glowAlpha.animateTo(0.85f, animationSpec = tween(650, easing = FastOutSlowInEasing))
            glowAlpha.animateTo(0.45f, animationSpec = tween(550, easing = FastOutSlowInEasing))
        }
        launch {
            glowScale.animateTo(1.22f, animationSpec = tween(950, easing = FastOutSlowInEasing))
        }

        delay(220L)
        launch {
            titleAlpha.animateTo(1f, animationSpec = tween(420, easing = FastOutSlowInEasing))
        }
        launch {
            titleSpacing.animateTo(6.5f, animationSpec = tween(560, easing = FastOutSlowInEasing))
        }

        delay(180L)
        launch {
            taglineAlpha.animateTo(1f, animationSpec = tween(400, easing = FastOutSlowInEasing))
        }

        delay(1050L)
        visible = false
    }

    val brandGradient = SharedAppTheme.colors.brandGradient
    val brandBrush = remember(brandGradient) { Brush.horizontalGradient(brandGradient) }
    val logoBrush = remember(brandGradient) { Brush.linearGradient(brandGradient) }
    val primaryColor = MaterialTheme.colorScheme.primary

    AnimatedVisibility(
        visible = visible,
        exit = fadeOut(animationSpec = tween(420, easing = FastOutSlowInEasing)) +
            scaleOut(targetScale = 1.06f, animationSpec = tween(420, easing = FastOutSlowInEasing)),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    visible = false
                },
            contentAlignment = Alignment.Center
        ) {
            // Quầng sáng hào quang điện ảnh ở giữa màn hình
            Box(
                modifier = Modifier
                    .size(260.dp)
                    .scale(glowScale.value)
                    .alpha(glowAlpha.value)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                primaryColor.copy(alpha = 0.36f),
                                primaryColor.copy(alpha = 0.12f),
                                Color.Transparent
                            )
                        )
                    )
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Khung Logo JKHX hiệu ứng nảy đàn hồi
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .scale(logoScale.value)
                        .alpha(logoAlpha.value)
                        .clip(RoundedCornerShape(24.dp))
                        .background(logoBrush)
                        .border(
                            width = 1.5.dp,
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.45f),
                                    primaryColor.copy(alpha = 0.4f)
                                )
                            ),
                            shape = RoundedCornerShape(24.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = strings.homeTitle,
                        tint = Color.White,
                        modifier = Modifier.size(54.dp)
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Chữ thương hiệu JKHX giãn dần theo phong cách điện ảnh
                Text(
                    text = "JKHX",
                    style = TextStyle(
                        brush = brandBrush,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.SansSerif,
                        letterSpacing = titleSpacing.value.sp
                    ),
                    modifier = Modifier.alpha(titleAlpha.value)
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Tagline hiển thị theo ngôn ngữ đã chọn
                Text(
                    text = strings.welcomeTagline,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.alpha(taglineAlpha.value)
                )
            }
        }
    }
}
