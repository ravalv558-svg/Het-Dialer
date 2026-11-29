package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Remembers a subtle ColorOS-inspired Aquamorphic radial ripple [IndicationNodeFactory] for
 * dialpad keys and action controls.
 *
 * The ripple originates at the exact touch point, expands smoothly with a soft translucent halo
 * and delicate crest ring, completes its outward motion on rapid taps, and dissolves cleanly on
 * release while keeping foreground digits razor-sharp.
 */
@Composable
fun rememberColorOsDialPadRipple(
    color: Color,
    maxAlpha: Float = 0.18f,
    expandDurationMillis: Int = 240,
    fadeDurationMillis: Int = 210,
    enabled: Boolean = true
): IndicationNodeFactory {
    return remember(color, maxAlpha, expandDurationMillis, fadeDurationMillis, enabled) {
        ColorOsDialPadRippleIndication(
            color = color,
            maxAlpha = maxAlpha,
            expandDurationMillis = expandDurationMillis,
            fadeDurationMillis = fadeDurationMillis,
            enabled = enabled
        )
    }
}

private class ColorOsDialPadRippleIndication(
    private val color: Color,
    private val maxAlpha: Float,
    private val expandDurationMillis: Int,
    private val fadeDurationMillis: Int,
    private val enabled: Boolean
) : IndicationNodeFactory {

    override fun create(interactionSource: InteractionSource): DelegatableNode {
        return ColorOsDialPadRippleNode(
            interactionSource = interactionSource,
            color = color,
            maxAlpha = maxAlpha,
            expandDurationMillis = expandDurationMillis,
            fadeDurationMillis = fadeDurationMillis,
            enabled = enabled
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ColorOsDialPadRippleIndication) return false
        return color == other.color &&
            maxAlpha == other.maxAlpha &&
            expandDurationMillis == other.expandDurationMillis &&
            fadeDurationMillis == other.fadeDurationMillis &&
            enabled == other.enabled
    }

    override fun hashCode(): Int {
        var result = color.hashCode()
        result = 31 * result + maxAlpha.hashCode()
        result = 31 * result + expandDurationMillis
        result = 31 * result + fadeDurationMillis
        result = 31 * result + enabled.hashCode()
        return result
    }
}

private class ColorOsDialPadRippleNode(
    private val interactionSource: InteractionSource,
    private val color: Color,
    private val maxAlpha: Float,
    private val expandDurationMillis: Int,
    private val fadeDurationMillis: Int,
    private val enabled: Boolean
) : Modifier.Node(), DrawModifierNode {

    private class RippleWave(
        val origin: Offset,
        val radiusProgress: Animatable<Float, *> = Animatable(0.16f),
        val alpha: Animatable<Float, *> = Animatable(0f),
        var expandJob: Job? = null
    )

    private val activeWaves = mutableListOf<RippleWave>()
    private val pressToWave = mutableMapOf<PressInteraction.Press, RippleWave>()
    private var isHovered = false
    private var isSimplePressed = false

    override fun onAttach() {
        coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        if (!enabled) {
                            isSimplePressed = true
                            invalidateDraw()
                        } else {
                            startWave(interaction)
                        }
                    }
                    is PressInteraction.Release -> {
                        if (!enabled) {
                            isSimplePressed = false
                            invalidateDraw()
                        } else {
                            finishWave(interaction.press)
                        }
                    }
                    is PressInteraction.Cancel -> {
                        if (!enabled) {
                            isSimplePressed = false
                            invalidateDraw()
                        } else {
                            finishWave(interaction.press)
                        }
                    }
                    is HoverInteraction.Enter -> {
                        isHovered = true
                        invalidateDraw()
                    }
                    is HoverInteraction.Exit -> {
                        isHovered = false
                        invalidateDraw()
                    }
                }
            }
        }
    }

    override fun onDetach() {
        activeWaves.clear()
        pressToWave.clear()
        isHovered = false
        isSimplePressed = false
    }

    private fun startWave(press: PressInteraction.Press) {
        // Keep rapid repeated taps smooth while bounding concurrent waves per key
        if (activeWaves.size >= MAX_CONCURRENT_WAVES) {
            activeWaves.removeAt(0)
        }
        val wave = RippleWave(origin = press.pressPosition)
        activeWaves.add(wave)
        pressToWave[press] = wave
        invalidateDraw()

        wave.expandJob = coroutineScope.launch {
            wave.radiusProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = expandDurationMillis.coerceAtLeast(80),
                    easing = FastOutSlowInEasing
                )
            )
        }
        coroutineScope.launch {
            wave.alpha.animateTo(
                targetValue = maxAlpha.coerceIn(0.04f, 0.35f),
                animationSpec = tween(
                    durationMillis = 75,
                    easing = FastOutSlowInEasing
                )
            )
        }
    }

    private fun finishWave(press: PressInteraction.Press) {
        val wave = pressToWave.remove(press) ?: return
        coroutineScope.launch {
            // Allow quick taps to finish most of their outward ripple before fading out
            if (wave.radiusProgress.value < 0.85f) {
                wave.expandJob?.cancel()
                wave.radiusProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = (expandDurationMillis / 2).coerceAtLeast(60),
                        easing = FastOutSlowInEasing
                    )
                )
            }
            wave.alpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = fadeDurationMillis.coerceAtLeast(80),
                    easing = LinearOutSlowInEasing
                )
            )
            activeWaves.remove(wave)
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        if (size.width > 0f && size.height > 0f) {
            if (isHovered) {
                drawRect(color = color.copy(alpha = (maxAlpha * 0.30f).coerceAtMost(0.08f)))
            }

            if (!enabled) {
                if (isSimplePressed) {
                    drawRect(color = color.copy(alpha = (maxAlpha * 0.75f).coerceAtMost(0.18f)))
                }
            } else if (activeWaves.isNotEmpty()) {
                val maxRadius = (hypot(size.width, size.height) * 0.65f).coerceAtLeast(1f)
                val ringStrokePx = 1.15.dp.toPx()

                for (i in 0 until activeWaves.size) {
                    val wave = activeWaves[i]
                    val currentAlpha = wave.alpha.value
                    if (currentAlpha <= 0.002f) continue

                    val progress = wave.radiusProgress.value.coerceIn(0.01f, 1f)
                    val radius = (maxRadius * progress).coerceAtLeast(1f)
                    val center = Offset(
                        x = wave.origin.x.coerceIn(0f, size.width),
                        y = wave.origin.y.coerceIn(0f, size.height)
                    )

                    // Soft ColorOS radial aura fill that fades smoothly toward its edge
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to color.copy(alpha = currentAlpha * 0.92f),
                            0.58f to color.copy(alpha = currentAlpha * 0.45f),
                            1.0f to Color.Transparent,
                            center = center,
                            radius = radius
                        ),
                        radius = radius,
                        center = center
                    )

                    // Subtle Aquamorphic outer crest shimmer that dissipates as the wave expands
                    val crestAlpha = currentAlpha * 0.48f * (1f - progress * 0.65f)
                    if (crestAlpha > 0.004f) {
                        drawCircle(
                            color = color.copy(alpha = crestAlpha),
                            radius = (radius * 0.90f).coerceAtLeast(1f),
                            center = center,
                            style = Stroke(width = ringStrokePx)
                        )
                    }
                }
            }
        }

        // Draw digits, T9 sub-labels, and icons crisply on top of the ripple aura
        drawContent()
    }

    private companion object {
        const val MAX_CONCURRENT_WAVES = 3
    }
}
