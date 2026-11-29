package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.telecom.CallRecordingManager
import com.example.ui.theme.ColorOsRed
import com.example.ui.theme.ColorOsWhite
import kotlin.math.roundToInt

/**
 * Distinct visual and interactive states for the InCallService Call Recording indicator toggle.
 */
enum class CallRecordingToggleVisualState {
    WAITING_TO_CONNECT,
    ON_HOLD,
    DISABLED_IN_SETTINGS,
    IDLE,
    PREPARING,
    RECORDING
}

/**
 * Resolves the deterministic visual state for [CallRecordingIndicatorToggle] from
 * Telecom call state and [CallRecordingManager] session state.
 */
fun resolveCallRecordingToggleState(
    isCallConnected: Boolean,
    isOnHold: Boolean,
    isFeatureEnabled: Boolean,
    isRecordingActive: Boolean,
    isAnnouncingConsent: Boolean
): CallRecordingToggleVisualState {
    if (!isCallConnected) return CallRecordingToggleVisualState.WAITING_TO_CONNECT
    if (isRecordingActive) return CallRecordingToggleVisualState.RECORDING
    if (isAnnouncingConsent) return CallRecordingToggleVisualState.PREPARING
    if (isOnHold) return CallRecordingToggleVisualState.ON_HOLD
    if (!isFeatureEnabled) return CallRecordingToggleVisualState.DISABLED_IN_SETTINGS
    return CallRecordingToggleVisualState.IDLE
}

/**
 * High-craft 'Call Recording' indicator toggle displayed in the InCallService UI (`ActiveCallScreen`).
 *
 * Visually reflects the live state of an ongoing recording session (idle, preparing/consent,
 * active recording with pulsing concentric halo + amplitude-reactive audio bars + live elapsed timer,
 * paused on hold, waiting to connect, or disabled in settings) and provides a single-tap tactile
 * switch to start or stop recording directly.
 */
@Composable
fun CallRecordingIndicatorToggle(
    isCallConnected: Boolean,
    isOnHold: Boolean,
    isFeatureEnabled: Boolean,
    isRecordingActive: Boolean,
    isAnnouncingConsent: Boolean,
    elapsedSeconds: Long,
    peakAmplitude: Int = 0,
    autoRecordEnabled: Boolean = false,
    onToggleRecording: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current

    val visualState = resolveCallRecordingToggleState(
        isCallConnected = isCallConnected,
        isOnHold = isOnHold,
        isFeatureEnabled = isFeatureEnabled,
        isRecordingActive = isRecordingActive,
        isAnnouncingConsent = isAnnouncingConsent
    )

    val isSwitchChecked = visualState == CallRecordingToggleVisualState.RECORDING ||
        visualState == CallRecordingToggleVisualState.PREPARING
    val isInteractive = visualState == CallRecordingToggleVisualState.RECORDING ||
        visualState == CallRecordingToggleVisualState.PREPARING ||
        visualState == CallRecordingToggleVisualState.IDLE ||
        visualState == CallRecordingToggleVisualState.DISABLED_IN_SETTINGS

    val formattedDuration = remember(elapsedSeconds) {
        CallRecordingManager.formatDurationShort(elapsedSeconds)
    }

    val titleText = stringResource(R.string.call_recording_toggle_title)
    val statusText = when (visualState) {
        CallRecordingToggleVisualState.RECORDING ->
            stringResource(R.string.call_recording_status_recording, formattedDuration)
        CallRecordingToggleVisualState.PREPARING ->
            stringResource(R.string.call_recording_status_preparing)
        CallRecordingToggleVisualState.IDLE ->
            if (autoRecordEnabled) {
                stringResource(R.string.call_recording_status_auto_ready)
            } else {
                stringResource(R.string.call_recording_status_ready)
            }
        CallRecordingToggleVisualState.ON_HOLD ->
            stringResource(R.string.call_recording_status_on_hold)
        CallRecordingToggleVisualState.WAITING_TO_CONNECT ->
            stringResource(R.string.call_recording_status_waiting_connect)
        CallRecordingToggleVisualState.DISABLED_IN_SETTINGS ->
            stringResource(R.string.call_recording_status_disabled)
    }

    val a11yDescription = when (visualState) {
        CallRecordingToggleVisualState.RECORDING ->
            stringResource(R.string.call_recording_a11y_active, formattedDuration)
        CallRecordingToggleVisualState.PREPARING ->
            stringResource(R.string.call_recording_a11y_preparing)
        CallRecordingToggleVisualState.IDLE ->
            stringResource(R.string.call_recording_a11y_idle)
        CallRecordingToggleVisualState.ON_HOLD,
        CallRecordingToggleVisualState.WAITING_TO_CONNECT,
        CallRecordingToggleVisualState.DISABLED_IN_SETTINGS ->
            stringResource(R.string.call_recording_a11y_unavailable)
    }

    val stateA11yLabel = when (visualState) {
        CallRecordingToggleVisualState.RECORDING -> stringResource(R.string.call_recording_state_on)
        CallRecordingToggleVisualState.PREPARING -> stringResource(R.string.call_recording_status_preparing)
        else -> stringResource(R.string.call_recording_state_off)
    }

    val crimsonAccent = Color(0xFFFF3B5C)
    val amberAccent = Color(0xFFFFB74D)

    val containerStartColor by animateColorAsState(
        targetValue = when (visualState) {
            CallRecordingToggleVisualState.RECORDING -> Color(0xCC4A1123)
            CallRecordingToggleVisualState.PREPARING -> Color(0xCC422815)
            CallRecordingToggleVisualState.IDLE -> Color(0x26FFFFFF)
            CallRecordingToggleVisualState.ON_HOLD,
            CallRecordingToggleVisualState.WAITING_TO_CONNECT,
            CallRecordingToggleVisualState.DISABLED_IN_SETTINGS -> Color(0x14FFFFFF)
        },
        animationSpec = tween(durationMillis = 240),
        label = "rec_toggle_bg_start"
    )

    val containerEndColor by animateColorAsState(
        targetValue = when (visualState) {
            CallRecordingToggleVisualState.RECORDING -> Color(0xCC280E24)
            CallRecordingToggleVisualState.PREPARING -> Color(0xCC2A1A22)
            CallRecordingToggleVisualState.IDLE -> Color(0x17FFFFFF)
            CallRecordingToggleVisualState.ON_HOLD,
            CallRecordingToggleVisualState.WAITING_TO_CONNECT,
            CallRecordingToggleVisualState.DISABLED_IN_SETTINGS -> Color(0x0DFFFFFF)
        },
        animationSpec = tween(durationMillis = 240),
        label = "rec_toggle_bg_end"
    )

    val borderColor by animateColorAsState(
        targetValue = when (visualState) {
            CallRecordingToggleVisualState.RECORDING -> crimsonAccent.copy(alpha = 0.72f)
            CallRecordingToggleVisualState.PREPARING -> amberAccent.copy(alpha = 0.65f)
            CallRecordingToggleVisualState.IDLE -> Color.White.copy(alpha = 0.24f)
            CallRecordingToggleVisualState.ON_HOLD,
            CallRecordingToggleVisualState.WAITING_TO_CONNECT,
            CallRecordingToggleVisualState.DISABLED_IN_SETTINGS -> Color.White.copy(alpha = 0.12f)
        },
        animationSpec = tween(durationMillis = 240),
        label = "rec_toggle_border"
    )

    val trackColor by animateColorAsState(
        targetValue = when (visualState) {
            CallRecordingToggleVisualState.RECORDING -> crimsonAccent
            CallRecordingToggleVisualState.PREPARING -> amberAccent
            CallRecordingToggleVisualState.IDLE -> Color.White.copy(alpha = 0.22f)
            CallRecordingToggleVisualState.ON_HOLD,
            CallRecordingToggleVisualState.WAITING_TO_CONNECT,
            CallRecordingToggleVisualState.DISABLED_IN_SETTINGS -> Color.White.copy(alpha = 0.10f)
        },
        animationSpec = tween(durationMillis = 220),
        label = "rec_toggle_track_color"
    )

    val thumbFraction by animateFloatAsState(
        targetValue = if (isSwitchChecked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "rec_toggle_thumb_fraction"
    )

    val pulseTransition = rememberInfiniteTransition(label = "rec_toggle_pulse_transition")
    val pulsePhase by pulseTransition.animateFloat(
        initialValue = 0.30f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 860),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rec_toggle_pulse_phase"
    )
    val wavePhase by pulseTransition.animateFloat(
        initialValue = 0.20f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 560),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rec_toggle_wave_phase"
    )

    val interactionSource = remember { MutableInteractionSource() }
    val pillShape = RoundedCornerShape(22.dp)

    Surface(
        color = Color.Transparent,
        shape = pillShape,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .minimumInteractiveComponentSize()
            .heightIn(min = 54.dp)
            .clip(pillShape)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(containerStartColor, containerEndColor)
                )
            )
            .drawBehind {
                if (visualState == CallRecordingToggleVisualState.RECORDING ||
                    visualState == CallRecordingToggleVisualState.PREPARING
                ) {
                    val glowColor = if (visualState == CallRecordingToggleVisualState.RECORDING) {
                        crimsonAccent
                    } else {
                        amberAccent
                    }
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                glowColor.copy(alpha = 0.24f * pulsePhase),
                                Color.Transparent
                            ),
                            center = Offset(30.dp.toPx(), size.height / 2f),
                            radius = size.height * 1.45f
                        ),
                        radius = size.height * 1.45f,
                        center = Offset(30.dp.toPx(), size.height / 2f)
                    )
                }
            }
            .border(width = 1.dp, color = borderColor, shape = pillShape)
            .toggleable(
                value = isSwitchChecked,
                enabled = isInteractive,
                role = Role.Switch,
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = ColorOsWhite),
                onValueChange = {
                    view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleRecording()
                }
            )
            .semantics {
                contentDescription = a11yDescription
                stateDescription = stateA11yLabel
            }
            .testTag("in_call_recording_indicator_toggle")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Left Status Emblem: pulsing concentric halo when recording/preparing, clean reticle when idle
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(
                        when (visualState) {
                            CallRecordingToggleVisualState.RECORDING -> crimsonAccent.copy(alpha = 0.22f)
                            CallRecordingToggleVisualState.PREPARING -> amberAccent.copy(alpha = 0.22f)
                            CallRecordingToggleVisualState.IDLE -> Color.White.copy(alpha = 0.12f)
                            else -> Color.White.copy(alpha = 0.06f)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Canvas(
                    modifier = Modifier
                        .size(20.dp)
                        .testTag("in_call_recording_toggle_dot")
                ) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val maxRadius = size.minDimension / 2f
                    when (visualState) {
                        CallRecordingToggleVisualState.RECORDING -> {
                            drawCircle(
                                color = crimsonAccent.copy(alpha = 0.26f * pulsePhase),
                                radius = maxRadius * (0.76f + 0.24f * pulsePhase),
                                center = center
                            )
                            drawCircle(
                                color = crimsonAccent.copy(alpha = 0.50f),
                                radius = maxRadius * 0.66f,
                                center = center
                            )
                            drawCircle(
                                color = ColorOsRed,
                                radius = maxRadius * 0.44f,
                                center = center
                            )
                        }
                        CallRecordingToggleVisualState.PREPARING -> {
                            drawCircle(
                                color = amberAccent.copy(alpha = 0.30f * pulsePhase),
                                radius = maxRadius * (0.74f + 0.24f * pulsePhase),
                                center = center
                            )
                            drawCircle(
                                color = amberAccent,
                                radius = maxRadius * 0.42f,
                                center = center
                            )
                        }
                        CallRecordingToggleVisualState.IDLE -> {
                            drawCircle(
                                color = ColorOsWhite.copy(alpha = 0.85f),
                                radius = maxRadius * 0.72f,
                                center = center,
                                style = Stroke(width = 1.6.dp.toPx())
                            )
                            drawCircle(
                                color = crimsonAccent.copy(alpha = 0.90f),
                                radius = maxRadius * 0.32f,
                                center = center
                            )
                        }
                        else -> {
                            drawCircle(
                                color = ColorOsWhite.copy(alpha = 0.38f),
                                radius = maxRadius * 0.72f,
                                center = center,
                                style = Stroke(width = 1.4.dp.toPx())
                            )
                            drawCircle(
                                color = ColorOsWhite.copy(alpha = 0.38f),
                                radius = maxRadius * 0.28f,
                                center = center
                            )
                        }
                    }
                }
            }

            // Center Label + Live Recording Status / Duration + Amplitude Waveform
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = titleText,
                        color = if (isInteractive) ColorOsWhite else ColorOsWhite.copy(alpha = 0.62f),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    AnimatedVisibility(
                        visible = visualState == CallRecordingToggleVisualState.RECORDING,
                        enter = fadeIn(animationSpec = tween(180)),
                        exit = fadeOut(animationSpec = tween(160))
                    ) {
                        val normalizedAmp = (peakAmplitude / 24000f).coerceIn(0.18f, 1.0f)
                        Canvas(
                            modifier = Modifier
                                .size(width = 18.dp, height = 12.dp)
                                .testTag("in_call_recording_toggle_waveform")
                        ) {
                            val barCount = 4
                            val barWidth = size.width / (barCount * 2f - 1f)
                            val factors = floatArrayOf(
                                (0.35f + 0.55f * wavePhase * normalizedAmp),
                                (0.95f - 0.35f * wavePhase) * (0.65f + 0.35f * normalizedAmp),
                                (0.45f + 0.50f * (1f - wavePhase * 0.6f)) * (0.65f + 0.35f * normalizedAmp),
                                (0.30f + 0.60f * wavePhase) * (0.60f + 0.40f * normalizedAmp)
                            )
                            factors.forEachIndexed { idx, factor ->
                                val barHeight = (size.height * factor).coerceIn(size.height * 0.24f, size.height)
                                val left = idx * barWidth * 2f
                                val top = (size.height - barHeight) / 2f
                                drawRoundRect(
                                    color = Color(0xFFFF96A8),
                                    topLeft = Offset(left, top),
                                    size = Size(barWidth, barHeight),
                                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                                )
                            }
                        }
                    }
                }

                Text(
                    text = statusText,
                    color = when (visualState) {
                        CallRecordingToggleVisualState.RECORDING -> Color(0xFFFFD6DF)
                        CallRecordingToggleVisualState.PREPARING -> Color(0xFFFFE0B2)
                        CallRecordingToggleVisualState.IDLE -> Color(0xFFD5CFE5)
                        else -> Color(0xFFA9A2BA)
                    },
                    fontSize = 12.sp,
                    fontWeight = if (visualState == CallRecordingToggleVisualState.RECORDING) {
                        FontWeight.SemiBold
                    } else {
                        FontWeight.Normal
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("in_call_recording_toggle_status_text")
                )
            }

            // Right Tactile Toggle Track + Spring-Animated Thumb
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (isSwitchChecked) {
                        stringResource(R.string.call_recording_state_on)
                    } else {
                        stringResource(R.string.call_recording_state_off)
                    },
                    color = when {
                        visualState == CallRecordingToggleVisualState.RECORDING -> Color(0xFFFFB2C0)
                        visualState == CallRecordingToggleVisualState.PREPARING -> Color(0xFFFFE0B2)
                        isInteractive -> Color(0xFFD5CFE5)
                        else -> Color(0xFF8F88A2)
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp
                )

                val trackWidth = 48.dp
                val trackHeight = 28.dp
                val thumbSize = 22.dp
                val horizontalPad = 3.dp

                Box(
                    modifier = Modifier
                        .size(width = trackWidth, height = trackHeight)
                        .clip(RoundedCornerShape(50))
                        .background(trackColor)
                        .border(
                            width = 0.8.dp,
                            color = if (isSwitchChecked) {
                                Color.White.copy(alpha = 0.28f)
                            } else {
                                Color.White.copy(alpha = 0.20f)
                            },
                            shape = RoundedCornerShape(50)
                        )
                        .padding(horizontal = horizontalPad)
                        .testTag("in_call_recording_toggle_switch_track"),
                    contentAlignment = Alignment.CenterStart
                ) {
                    val maxTravelDp = trackWidth - thumbSize - (horizontalPad * 2)
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    x = (maxTravelDp.toPx() * thumbFraction).roundToInt(),
                                    y = 0
                                )
                            }
                            .size(thumbSize)
                            .clip(CircleShape)
                            .background(
                                if (isInteractive) ColorOsWhite else ColorOsWhite.copy(alpha = 0.55f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (visualState == CallRecordingToggleVisualState.RECORDING) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(crimsonAccent)
                            )
                        } else if (visualState == CallRecordingToggleVisualState.IDLE) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(crimsonAccent.copy(alpha = 0.72f))
                            )
                        }
                    }
                }
            }
        }
    }
}
