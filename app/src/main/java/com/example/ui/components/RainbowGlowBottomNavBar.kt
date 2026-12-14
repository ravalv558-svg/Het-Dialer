package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.AppBackgroundStyle
import com.example.ui.theme.LocalPersonalizationConfig
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Main bottom navigation tabs for HET Dialer.
 * Preserves the exact main destinations and test tags while providing type-safe
 * selection logic and accessibility metadata.
 */
enum class DialerBottomTab(
    val index: Int,
    val label: String,
    val testTag: String,
    val contentDescription: String
) {
    PHONE(
        index = 0,
        label = "Phone",
        testTag = "nav_tab_calls",
        contentDescription = "Phone tab, keypad and recent calls"
    ),
    CONTACTS(
        index = 1,
        label = "Contacts",
        testTag = "nav_tab_contacts",
        contentDescription = "Contacts tab"
    );

    companion object {
        val all: List<DialerBottomTab> = entries

        fun fromIndex(index: Int): DialerBottomTab {
            return entries.firstOrNull { it.index == index } ?: PHONE
        }

        fun clampIndex(index: Int): Int {
            return fromIndex(index).index
        }
    }
}

/**
 * Result of switching between bottom navigation tabs, including slide direction
 * for smooth spring transitions.
 */
data class BottomTabSelectionResult(
    val selectedTab: DialerBottomTab,
    val previousTab: DialerBottomTab,
    val direction: Int,
    val didChange: Boolean
)

/**
 * Pure navigation selection helper so tab transitions and index clamping are
 * deterministic and unit-testable.
 */
fun selectBottomTabState(
    currentIndex: Int,
    requestedIndex: Int
): BottomTabSelectionResult {
    val previous = DialerBottomTab.fromIndex(currentIndex)
    val next = DialerBottomTab.fromIndex(requestedIndex)
    val direction = when {
        next.index > previous.index -> 1
        next.index < previous.index -> -1
        else -> 0
    }
    return BottomTabSelectionResult(
        selectedTab = next,
        previousTab = previous,
        direction = direction,
        didChange = next != previous
    )
}

/**
 * Full 6-color rainbow spectrum (red, orange, yellow, green, blue, violet) wrapping
 * smoothly back to red for seamless continuous hue animation.
 */
internal val RainbowBorderSpectrum: List<Color> = listOf(
    Color(0xFFFF3B30), // Red
    Color(0xFFFF9500), // Orange
    Color(0xFFFFCC00), // Yellow
    Color(0xFF34C759), // Green
    Color(0xFF0A84FF), // Blue
    Color(0xFFAF52DE), // Violet
    Color(0xFFFF3B30)  // Seamless wrap back to Red
)

/**
 * Slightly deeper jewel-toned rainbow spectrum used for the filled selected-icon
 * pill so crisp white icons remain effortlessly readable in both light and dark modes.
 */
internal val RainbowSelectedPillSpectrum: List<Color> = listOf(
    Color(0xFFE53935), // Rich Red
    Color(0xFFF57C00), // Warm Amber-Orange
    Color(0xFF10B981), // Emerald Green
    Color(0xFF2563EB), // Royal Blue
    Color(0xFF8B5CF6), // Vivid Violet
    Color(0xFFE53935)  // Wrap
)

/**
 * Floating Rainbow Glow Bottom Navigation Bar (v1.4.0):
 * - Lifted pill shape with soft rounded corners and subtle multi-layered rainbow outer glow
 * - Smooth, slow, battery-friendly rainbow gradient border that pauses when screen is not visible
 * - Sliding spring indicator that glides between tabs
 * - Selected icon sits inside a filled rainbow-gradient pill with a springy bounce & bold label
 * - Respects system navigation bar insets and guarantees >= 48dp touch targets
 */
@Composable
fun RainbowGlowBottomNavigationBar(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val personalization = LocalPersonalizationConfig.current
    val colorScheme = MaterialTheme.colorScheme
    val isDarkTheme = colorScheme.surface.luminance() < 0.45f
    val activeTab = DialerBottomTab.fromIndex(selectedTab)
    val tabs = DialerBottomTab.all

    // Battery-friendly lifecycle-aware hue rotation: pauses automatically when off-screen
    val lifecycleOwner = LocalLifecycleOwner.current
    var isScreenVisible by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isScreenVisible = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val rainbowPhaseAnim = remember { Animatable(0f) }
    LaunchedEffect(isScreenVisible) {
        if (isScreenVisible) {
            val startPhase = rainbowPhaseAnim.value % 360f
            rainbowPhaseAnim.snapTo(startPhase)
            rainbowPhaseAnim.animateTo(
                targetValue = startPhase + 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 8500, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                )
            )
        }
    }
    val rainbowPhaseDegrees = rainbowPhaseAnim.value % 360f

    val useGlassNav = personalization.homeDialer.backgroundStyle != AppBackgroundStyle.THEME_SOLID &&
        personalization.visualEffects.glassmorphismEnabled
    val pillSurfaceColor = when {
        useGlassNav -> colorScheme.surface.copy(
            alpha = (1f - personalization.visualEffects.glassTransparency * 0.28f).coerceIn(0.80f, 0.96f)
        )
        isDarkTheme -> colorScheme.surface.copy(alpha = 0.96f)
        else -> colorScheme.surface.copy(alpha = 0.98f)
    }

    val pillShape = RoundedCornerShape(34.dp)
    val inactiveColor = colorScheme.onSurfaceVariant.copy(alpha = if (isDarkTheme) 0.72f else 0.74f)
    val activeLabelColor = colorScheme.onSurface

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp)
            .testTag("rainbow_bottom_nav_bar"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp)
                .height(68.dp)
                // Soft coloured rainbow outer glow behind the floating pill
                .drawBehind {
                    val cornerPx = 34.dp.toPx()
                    val outerGlowAlpha = if (isDarkTheme) 0.16f else 0.11f
                    val innerGlowAlpha = if (isDarkTheme) 0.24f else 0.16f
                    val glowColorsOuter = RainbowBorderSpectrum.map { it.copy(alpha = outerGlowAlpha) }
                    val glowColorsInner = RainbowBorderSpectrum.map { it.copy(alpha = innerGlowAlpha) }

                    withTransform({
                        rotate(degrees = rainbowPhaseDegrees, pivot = center)
                    }) {
                        val spreadOuter = 8.dp.toPx()
                        drawRoundRect(
                            brush = Brush.sweepGradient(colors = glowColorsOuter, center = center),
                            topLeft = Offset(-spreadOuter, -spreadOuter * 0.65f),
                            size = Size(
                                width = size.width + spreadOuter * 2f,
                                height = size.height + spreadOuter * 1.85f
                            ),
                            cornerRadius = CornerRadius(cornerPx + spreadOuter, cornerPx + spreadOuter)
                        )
                        val spreadInner = 3.5.dp.toPx()
                        drawRoundRect(
                            brush = Brush.sweepGradient(colors = glowColorsInner, center = center),
                            topLeft = Offset(-spreadInner, -spreadInner * 0.5f),
                            size = Size(
                                width = size.width + spreadInner * 2f,
                                height = size.height + spreadInner * 1.4f
                            ),
                            cornerRadius = CornerRadius(cornerPx + spreadInner, cornerPx + spreadInner)
                        )
                    }
                }
                .shadow(
                    elevation = if (isDarkTheme) 14.dp else 10.dp,
                    shape = pillShape,
                    ambientColor = Color(0xFF0A84FF).copy(alpha = if (isDarkTheme) 0.28f else 0.14f),
                    spotColor = Color(0xFFAF52DE).copy(alpha = if (isDarkTheme) 0.30f else 0.16f)
                )
                .clip(pillShape)
                .background(pillSurfaceColor)
                // Flowing animated rainbow border around the pill perimeter
                .drawWithContent {
                    drawContent()
                    val borderStrokePx = 2.dp.toPx()
                    val halfStroke = borderStrokePx / 2f
                    val cornerPx = 34.dp.toPx() - halfStroke
                    val borderAlpha = if (isDarkTheme) 0.92f else 0.85f
                    val borderBrush = Brush.sweepGradient(
                        colors = RainbowBorderSpectrum.map { it.copy(alpha = borderAlpha) },
                        center = center
                    )
                    withTransform({
                        rotate(degrees = rainbowPhaseDegrees, pivot = center)
                    }) {
                        drawRoundRect(
                            brush = borderBrush,
                            topLeft = Offset(halfStroke, halfStroke),
                            size = Size(size.width - borderStrokePx, size.height - borderStrokePx),
                            cornerRadius = CornerRadius(cornerPx, cornerPx),
                            style = Stroke(width = borderStrokePx)
                        )
                    }
                    // Subtle top specular rim for tactile depth
                    val innerInset = borderStrokePx + 0.5.dp.toPx()
                    drawRoundRect(
                        color = Color.White.copy(alpha = if (isDarkTheme) 0.08f else 0.45f),
                        topLeft = Offset(innerInset, innerInset),
                        size = Size(size.width - innerInset * 2f, size.height - innerInset * 2f),
                        cornerRadius = CornerRadius(
                            (34.dp.toPx() - innerInset).coerceAtLeast(0f),
                            (34.dp.toPx() - innerInset).coerceAtLeast(0f)
                        ),
                        style = Stroke(width = 0.8.dp.toPx())
                    )
                }
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp, vertical = 5.dp)
            ) {
                val tabWidth = maxWidth / tabs.size
                val slidingIndicatorOffset by animateDpAsState(
                    targetValue = tabWidth * activeTab.index,
                    animationSpec = spring(
                        dampingRatio = 0.72f,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "rainbow_nav_sliding_indicator"
                )

                // Soft tinted sliding capsule that springs smoothly between tabs
                Box(
                    modifier = Modifier
                        .offset(x = slidingIndicatorOffset)
                        .width(tabWidth)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(28.dp))
                        .background(
                            if (isDarkTheme) {
                                Color.White.copy(alpha = 0.07f)
                            } else {
                                Color(0xFF0A84FF).copy(alpha = 0.06f)
                            }
                        )
                        .testTag("rainbow_nav_sliding_indicator")
                )

                // Main Tab Items Row
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabs.forEach { tab ->
                        val isSelected = tab == activeTab
                        RainbowGlowTabItem(
                            tab = tab,
                            isSelected = isSelected,
                            rainbowPhaseDegrees = rainbowPhaseDegrees,
                            activeLabelColor = activeLabelColor,
                            inactiveColor = inactiveColor,
                            isDarkTheme = isDarkTheme,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectTab(tab.index)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RainbowGlowTabItem(
    tab: DialerBottomTab,
    isSelected: Boolean,
    rainbowPhaseDegrees: Float,
    activeLabelColor: Color,
    inactiveColor: Color,
    isDarkTheme: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Springy scale bounce when selected
    val iconScale by animateFloatAsState(
        targetValue = if (isSelected) 1.08f else 0.94f,
        animationSpec = spring(
            dampingRatio = 0.48f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "tab_icon_scale_${tab.name}"
    )

    val labelColor by animateColorAsState(
        targetValue = if (isSelected) activeLabelColor else inactiveColor,
        animationSpec = tween(durationMillis = 180),
        label = "tab_label_color_${tab.name}"
    )

    // Slowly shifting linear gradient vector for the selected icon's rainbow pill
    val rad = (rainbowPhaseDegrees * PI / 180.0)
    val dx = cos(rad).toFloat()
    val dy = sin(rad).toFloat()

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .clickable(onClick = onClick)
            .semantics {
                selected = isSelected
                role = Role.Tab
                contentDescription = tab.contentDescription
            }
            .testTag(tab.testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .width(52.dp)
                .height(31.dp)
                .scale(iconScale)
                .then(
                    if (isSelected) {
                        Modifier
                            .shadow(
                                elevation = if (isDarkTheme) 8.dp else 5.dp,
                                shape = RoundedCornerShape(16.dp),
                                ambientColor = Color(0xFF0A84FF).copy(alpha = 0.40f),
                                spotColor = Color(0xFFAF52DE).copy(alpha = 0.45f)
                            )
                            .clip(RoundedCornerShape(16.dp))
                            .drawBehind {
                                val start = Offset(
                                    x = size.width * (0.5f - 0.5f * dx),
                                    y = size.height * (0.5f - 0.5f * dy)
                                )
                                val end = Offset(
                                    x = size.width * (0.5f + 0.5f * dx),
                                    y = size.height * (0.5f + 0.5f * dy)
                                )
                                drawRect(
                                    brush = Brush.linearGradient(
                                        colors = RainbowSelectedPillSpectrum,
                                        start = start,
                                        end = end
                                    )
                                )
                                // Subtle contrast veil so white icons stay razor sharp
                                drawRect(color = Color.Black.copy(alpha = 0.14f))
                            }
                    } else {
                        Modifier.clip(RoundedCornerShape(16.dp))
                    }
                )
                .testTag("${tab.testTag}_icon_pill"),
            contentAlignment = Alignment.Center
        ) {
            val iconTint = if (isSelected) Color.White else inactiveColor
            when (tab) {
                DialerBottomTab.PHONE -> {
                    Icon(
                        imageVector = if (isSelected) Icons.Filled.Call else Icons.Outlined.Call,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(if (isSelected) 21.dp else 20.dp)
                    )
                }
                DialerBottomTab.CONTACTS -> {
                    ContactsBookNavIcon(
                        selected = isSelected,
                        tint = iconTint,
                        cutoutColor = if (isSelected) Color(0xFF1D4ED8) else MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(if (isSelected) 21.dp else 20.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(3.dp))

        Text(
            text = tab.label,
            color = labelColor,
            fontSize = 11.5.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 13.sp
        )
    }
}
