package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.DialpadCallButtonStyle
import com.example.model.PersonalizationConfig
import com.example.ui.personalization.isPersonalizationDark

/**
 * Renders the central dial pad Call button with one of 8 distinct visual designs,
 * using a clean vector telephone handset icon across all styles.
 */
@Composable
fun DialpadCallButtonVisual(
    style: DialpadCallButtonStyle,
    config: PersonalizationConfig,
    modifier: Modifier = Modifier,
    iconSize: Dp = 28.dp,
    contentDescription: String? = null
) {
    if (style == DialpadCallButtonStyle.DEVASHISH_PHOTO) {
        Box(
            modifier = modifier,
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.het_phone_call_button),
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    val isDark = isPersonalizationDark(config)
    val pillShape = RoundedCornerShape(percent = 50)
    val useCustomAccent = config.homeDialer.useCustomDialerAccent
    val customBase = config.homeDialer.customCallButtonColor
    val customLight = lerp(customBase, Color.White, 0.22f)
    val customDark = lerp(customBase, Color.Black, 0.24f)
    val customIconTint = if (customBase.luminance() > 0.68f) {
        Color(0xFF0E1726)
    } else {
        Color.White
    }

    val shadowColor = if (useCustomAccent) {
        when (style) {
            DialpadCallButtonStyle.DEVASHISH_PHOTO,
            DialpadCallButtonStyle.MINIMAL_OUTLINE -> Color.Transparent
            else -> customBase
        }
    } else {
        when (style) {
            DialpadCallButtonStyle.DEVASHISH_PHOTO -> Color.Transparent
            DialpadCallButtonStyle.CLASSIC_PHONE -> Color(0xFF12C43C)
            DialpadCallButtonStyle.LIQUID_GLASS -> Color(0xFF0A84FF)
            DialpadCallButtonStyle.NEON_BLUE -> Color(0xFF00E5FF)
            DialpadCallButtonStyle.PREMIUM_3D -> Color(0xFF097E2B)
            DialpadCallButtonStyle.MINIMAL_OUTLINE -> Color.Transparent
            DialpadCallButtonStyle.GRADIENT_GLOW -> Color(0xFF00D4FF)
            DialpadCallButtonStyle.MIDNIGHT_SAPPHIRE -> Color(0xFF1E3A8A)
            DialpadCallButtonStyle.AURORA_GLASS -> Color(0xFF38BDF8)
        }
    }

    val shadowElevation = when (style) {
        DialpadCallButtonStyle.MINIMAL_OUTLINE -> 0.dp
        DialpadCallButtonStyle.NEON_BLUE,
        DialpadCallButtonStyle.GRADIENT_GLOW,
        DialpadCallButtonStyle.PREMIUM_3D -> 12.dp
        else -> 8.dp
    }

    val backgroundBrush = if (useCustomAccent) {
        when (style) {
            DialpadCallButtonStyle.DEVASHISH_PHOTO,
            DialpadCallButtonStyle.CLASSIC_PHONE -> Brush.verticalGradient(
                colors = listOf(customLight, customBase, customDark)
            )
            DialpadCallButtonStyle.LIQUID_GLASS -> Brush.linearGradient(
                colors = listOf(
                    customLight.copy(alpha = if (isDark) 0.48f else 0.84f),
                    customBase.copy(alpha = if (isDark) 0.36f else 0.90f)
                )
            )
            DialpadCallButtonStyle.NEON_BLUE -> Brush.verticalGradient(
                colors = listOf(
                    androidx.compose.ui.graphics.lerp(customDark, Color(0xFF050C1D), 0.72f),
                    Color(0xFF050C1D)
                )
            )
            DialpadCallButtonStyle.PREMIUM_3D -> Brush.verticalGradient(
                colors = listOf(
                    androidx.compose.ui.graphics.lerp(customBase, Color.White, 0.34f),
                    customBase,
                    androidx.compose.ui.graphics.lerp(customBase, Color.Black, 0.34f)
                )
            )
            DialpadCallButtonStyle.MINIMAL_OUTLINE -> Brush.verticalGradient(
                colors = listOf(customBase.copy(alpha = 0.10f), customBase.copy(alpha = 0.04f))
            )
            DialpadCallButtonStyle.GRADIENT_GLOW -> Brush.linearGradient(
                colors = listOf(customLight, customBase, config.secondaryColor)
            )
            DialpadCallButtonStyle.MIDNIGHT_SAPPHIRE -> Brush.linearGradient(
                colors = listOf(
                    androidx.compose.ui.graphics.lerp(customDark, Color(0xFF091126), 0.55f),
                    customBase,
                    androidx.compose.ui.graphics.lerp(customDark, Color(0xFF091126), 0.65f)
                )
            )
            DialpadCallButtonStyle.AURORA_GLASS -> Brush.linearGradient(
                colors = listOf(
                    customLight.copy(alpha = if (isDark) 0.64f else 0.88f),
                    customBase.copy(alpha = if (isDark) 0.58f else 0.86f),
                    config.accentColor.copy(alpha = if (isDark) 0.54f else 0.84f)
                )
            )
        }
    } else {
        when (style) {
            DialpadCallButtonStyle.DEVASHISH_PHOTO,
            DialpadCallButtonStyle.CLASSIC_PHONE -> Brush.verticalGradient(
                colors = listOf(Color(0xFF1AD14F), Color(0xFF0EA638))
            )
            DialpadCallButtonStyle.LIQUID_GLASS -> Brush.linearGradient(
                colors = if (isDark) {
                    listOf(
                        Color(0xFF38BDF8).copy(alpha = 0.42f),
                        Color(0xFF0A84FF).copy(alpha = 0.34f)
                    )
                } else {
                    listOf(
                        Color(0xFF38BDF8).copy(alpha = 0.82f),
                        Color(0xFF0A84FF).copy(alpha = 0.88f)
                    )
                }
            )
            DialpadCallButtonStyle.NEON_BLUE -> Brush.verticalGradient(
                colors = listOf(Color(0xFF08142B), Color(0xFF050C1D))
            )
            DialpadCallButtonStyle.PREMIUM_3D -> Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF47F07A),
                    Color(0xFF15C348),
                    Color(0xFF087D29)
                )
            )
            DialpadCallButtonStyle.MINIMAL_OUTLINE -> Brush.verticalGradient(
                colors = if (isDark) {
                    listOf(Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.02f))
                } else {
                    listOf(Color(0xFF0A84FF).copy(alpha = 0.07f), Color(0xFF38BDF8).copy(alpha = 0.04f))
                }
            )
            DialpadCallButtonStyle.GRADIENT_GLOW -> Brush.linearGradient(
                colors = listOf(
                    Color(0xFF00D4FF),
                    Color(0xFF0A84FF),
                    Color(0xFF12C43C)
                )
            )
            DialpadCallButtonStyle.MIDNIGHT_SAPPHIRE -> Brush.linearGradient(
                colors = listOf(
                    Color(0xFF0B152E),
                    Color(0xFF1B3572),
                    Color(0xFF091126)
                )
            )
            DialpadCallButtonStyle.AURORA_GLASS -> Brush.linearGradient(
                colors = listOf(
                    Color(0xFF06B6D4).copy(alpha = if (isDark) 0.62f else 0.86f),
                    Color(0xFF3B82F6).copy(alpha = if (isDark) 0.56f else 0.84f),
                    Color(0xFF6366F1).copy(alpha = if (isDark) 0.54f else 0.82f),
                    Color(0xFF10B981).copy(alpha = if (isDark) 0.58f else 0.84f)
                )
            )
        }
    }

    val borderBrush: Brush? = when (style) {
        DialpadCallButtonStyle.DEVASHISH_PHOTO,
        DialpadCallButtonStyle.CLASSIC_PHONE -> null
        DialpadCallButtonStyle.LIQUID_GLASS -> Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.82f),
                (if (useCustomAccent) customLight else Color(0xFF7DD3FC)).copy(alpha = 0.55f),
                Color.White.copy(alpha = 0.35f)
            )
        )
        DialpadCallButtonStyle.NEON_BLUE -> Brush.horizontalGradient(
            colors = if (useCustomAccent) {
                listOf(customLight, customBase, customLight)
            } else {
                listOf(Color(0xFF00F0FF), Color(0xFF2979FF), Color(0xFF00E5FF))
            }
        )
        DialpadCallButtonStyle.PREMIUM_3D -> Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.65f),
                (if (useCustomAccent) customDark else Color(0xFF065F1E)).copy(alpha = 0.85f)
            )
        )
        DialpadCallButtonStyle.MINIMAL_OUTLINE -> {
            val strokeColor = if (useCustomAccent) {
                customBase
            } else if (isDark) {
                Color(0xFF7DD3FC)
            } else {
                Color(0xFF0A84FF)
            }
            Brush.linearGradient(listOf(strokeColor, strokeColor.copy(alpha = 0.78f)))
        }
        DialpadCallButtonStyle.GRADIENT_GLOW -> Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.55f),
                (if (useCustomAccent) customLight else Color(0xFF7DD3FC)).copy(alpha = 0.40f)
            )
        )
        DialpadCallButtonStyle.MIDNIGHT_SAPPHIRE -> Brush.linearGradient(
            colors = if (useCustomAccent) {
                listOf(
                    customLight.copy(alpha = 0.85f),
                    customDark.copy(alpha = 0.65f),
                    customBase.copy(alpha = 0.82f)
                )
            } else {
                listOf(
                    Color(0xFF93C5FD).copy(alpha = 0.82f),
                    Color(0xFF1E40AF).copy(alpha = 0.65f),
                    Color(0xFF60A5FA).copy(alpha = 0.78f)
                )
            }
        )
        DialpadCallButtonStyle.AURORA_GLASS -> Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.78f),
                (if (useCustomAccent) customLight else Color(0xFFA5F3FC)).copy(alpha = 0.55f),
                Color.White.copy(alpha = 0.40f)
            )
        )
    }

    val borderWidth = when (style) {
        DialpadCallButtonStyle.CLASSIC_PHONE -> 0.dp
        DialpadCallButtonStyle.NEON_BLUE,
        DialpadCallButtonStyle.MINIMAL_OUTLINE -> 1.8.dp
        DialpadCallButtonStyle.LIQUID_GLASS,
        DialpadCallButtonStyle.MIDNIGHT_SAPPHIRE,
        DialpadCallButtonStyle.AURORA_GLASS -> 1.3.dp
        else -> 1.dp
    }

    val iconTint = if (useCustomAccent) {
        when (style) {
            DialpadCallButtonStyle.NEON_BLUE -> customLight
            DialpadCallButtonStyle.MINIMAL_OUTLINE -> customBase
            DialpadCallButtonStyle.MIDNIGHT_SAPPHIRE -> customLight
            else -> customIconTint
        }
    } else {
        when (style) {
            DialpadCallButtonStyle.NEON_BLUE -> Color(0xFF67E8F9)
            DialpadCallButtonStyle.MINIMAL_OUTLINE -> if (isDark) Color(0xFFBAE6FD) else Color(0xFF0A84FF)
            DialpadCallButtonStyle.MIDNIGHT_SAPPHIRE -> Color(0xFFE0F2FE)
            else -> Color.White
        }
    }

    val iconVector = if (style == DialpadCallButtonStyle.MINIMAL_OUTLINE) {
        Icons.Outlined.Call
    } else {
        Icons.Filled.Call
    }

    Box(
        modifier = modifier
            .then(
                if (shadowElevation > 0.dp) {
                    Modifier.shadow(
                        elevation = shadowElevation,
                        shape = pillShape,
                        ambientColor = shadowColor.copy(alpha = 0.50f),
                        spotColor = shadowColor.copy(alpha = 0.62f)
                    )
                } else {
                    Modifier
                }
            )
            .clip(pillShape)
            .background(brush = backgroundBrush)
            .then(
                if (borderBrush != null && borderWidth > 0.dp) {
                    Modifier.border(width = borderWidth, brush = borderBrush, shape = pillShape)
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        // Gloss highlights, 3D specular bevel, and luminous inner rim accents
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            when (style) {
                DialpadCallButtonStyle.LIQUID_GLASS,
                DialpadCallButtonStyle.AURORA_GLASS -> {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.42f),
                                Color.Transparent
                            ),
                            startY = 0f,
                            endY = h * 0.54f
                        ),
                        topLeft = Offset(w * 0.08f, h * 0.06f),
                        size = Size(w * 0.84f, h * 0.44f),
                        cornerRadius = CornerRadius(h * 0.30f, h * 0.30f)
                    )
                }
                DialpadCallButtonStyle.PREMIUM_3D -> {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.50f),
                                Color.Transparent
                            ),
                            startY = 0f,
                            endY = h * 0.46f
                        ),
                        topLeft = Offset(w * 0.10f, h * 0.06f),
                        size = Size(w * 0.80f, h * 0.38f),
                        cornerRadius = CornerRadius(h * 0.28f, h * 0.28f)
                    )
                }
                DialpadCallButtonStyle.NEON_BLUE -> {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF00E5FF).copy(alpha = 0.28f),
                                Color.Transparent
                            ),
                            center = Offset(w * 0.5f, h * 0.5f),
                            radius = maxOf(w, h) * 0.62f
                        ),
                        center = Offset(w * 0.5f, h * 0.5f),
                        radius = maxOf(w, h) * 0.62f
                    )
                }
                DialpadCallButtonStyle.MIDNIGHT_SAPPHIRE -> {
                    drawLine(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFF93C5FD).copy(alpha = 0.28f),
                                Color.Transparent
                            )
                        ),
                        start = Offset(w * 0.12f, h * 0.16f),
                        end = Offset(w * 0.88f, h * 0.84f),
                        strokeWidth = h * 0.16f
                    )
                }
                DialpadCallButtonStyle.GRADIENT_GLOW -> {
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.26f),
                        topLeft = Offset(2.dp.toPx(), 2.dp.toPx()),
                        size = Size(w - 4.dp.toPx(), h - 4.dp.toPx()),
                        cornerRadius = CornerRadius(h / 2f, h / 2f),
                        style = Stroke(width = 1.dp.toPx())
                    )
                }
                else -> Unit
            }
        }

        Icon(
            imageVector = iconVector,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(iconSize)
        )
    }
}
