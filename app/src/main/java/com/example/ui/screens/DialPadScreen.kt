package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.PersonalizationManager
import com.example.model.DialpadButtonVisualStyle
import com.example.model.DialpadCallButtonStyle
import com.example.model.SpeedDialEntry
import com.example.ui.components.DialpadCallButtonVisual
import com.example.ui.components.OutlinedBackspaceIcon
import com.example.ui.components.TenDotKeypadIcon
import com.example.ui.components.VoicemailReelIcon
import com.example.ui.components.rememberColorOsDialPadRipple
import com.example.ui.theme.LocalPersonalizationConfig
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.launch

/**
 * Immutable descriptor for a single key in the 3x4 telephone keypad grid.
 */
@Immutable
data class DialPadKeySpec(
    val digit: String,
    val letters: String,
    val longPressChar: Char? = null,
    val isVoicemailKey: Boolean = false
)

/**
 * Standard 12-key telephone keypad layout ordered for a 3-column grid:
 * 1, 2, 3 / 4, 5, 6 / 7, 8, 9 / *, 0, #.
 */
val StandardDialPadKeys: List<DialPadKeySpec> = listOf(
    DialPadKeySpec(digit = "1", letters = "", isVoicemailKey = true),
    DialPadKeySpec(digit = "2", letters = "ABC"),
    DialPadKeySpec(digit = "3", letters = "DEF"),
    DialPadKeySpec(digit = "4", letters = "GHI"),
    DialPadKeySpec(digit = "5", letters = "JKL"),
    DialPadKeySpec(digit = "6", letters = "MNO"),
    DialPadKeySpec(digit = "7", letters = "PQRS"),
    DialPadKeySpec(digit = "8", letters = "TUV"),
    DialPadKeySpec(digit = "9", letters = "WXYZ"),
    DialPadKeySpec(digit = "*", letters = ",", longPressChar = ','),
    DialPadKeySpec(digit = "0", letters = "+", longPressChar = '+'),
    DialPadKeySpec(digit = "#", letters = ";", longPressChar = ';')
)

/**
 * Main ColorOS-inspired [DialPadScreen] component featuring:
 * - Soft radial atmospheric header backdrop aligned with [MaterialTheme.colorScheme]
 * - Auto-scaling formatted phone number display with Paste, Copy, and Add-to-Contacts actions
 * - Elevated rounded keypad deck with a 3-column [LazyVerticalGrid] for 0-9, *, and #
 * - Tactile key micro-interactions, T9 letter subtitles, speed-dial badges, and long-press shortcuts
 * - Signature emerald Call button with bottom action controls and safe-area inset handling
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DialPadScreen(
    dialInput: String,
    formattedDialInput: String = dialInput,
    simStatusLabel: String = "SIM 1",
    liveMatchCount: Int = 0,
    speedDialEntries: Map<Int, SpeedDialEntry> = emptyMap(),
    onDigitClick: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClearAll: () -> Unit,
    onCallClick: () -> Unit,
    onPasteText: (String) -> Unit = {},
    onSpeedDialLongPress: (Int) -> Unit = {},
    onAddContactClick: (() -> Unit)? = null,
    onCollapseDialPad: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val personalization = LocalPersonalizationConfig.current
    val colorScheme = MaterialTheme.colorScheme
    val isGlassSheet = personalization.homeDialer.dialpadGlassSheet

    val accentColor = when {
        personalization.homeDialer.useCustomDialerAccent -> personalization.homeDialer.customDialpadAccentColor
        personalization.useCustomColors -> personalization.primaryColor
        else -> colorScheme.primary
    }
    val deckSurfaceColor = if (isGlassSheet) {
        colorScheme.surface.copy(
            alpha = (1f - personalization.visualEffects.glassTransparency * 0.4f).coerceIn(0.68f, 0.94f)
        )
    } else {
        colorScheme.surface
    }
    val pillBgColor = colorScheme.surfaceVariant
    val textPrimary = colorScheme.onSurface
    val textSecondary = colorScheme.onSurfaceVariant

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .drawBehind {
                // Soft ColorOS-inspired atmospheric emerald aura along the top edge
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.11f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.08f),
                        radius = size.maxDimension * 0.72f
                    )
                )
            }
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .testTag("dialpad_screen"),
        contentAlignment = Alignment.BottomCenter
    ) {
        val isCompactHeight = maxHeight < 600.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 540.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top ColorOS-style status bar (Screen label + active SIM pill)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = if (isCompactHeight) 6.dp else 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.dialpad_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                if (simStatusLabel.isNotBlank()) {
                    Surface(
                        color = pillBgColor,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.testTag("dialpad_sim_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SimCard,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = simStatusLabel,
                                color = textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Center Number Display Area
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                val dynamicFontSize = when {
                    formattedDialInput.length > 16 -> 22.sp
                    formattedDialInput.length > 12 -> 28.sp
                    isCompactHeight -> 30.sp
                    else -> 36.sp
                }

                BasicTextField(
                    value = formattedDialInput,
                    onValueChange = { updatedText ->
                        val rawFiltered = updatedText.filter {
                            it.isDigit() || it == '+' || it == '*' || it == '#' || it == ',' || it == ';'
                        }
                        onPasteText(rawFiltered)
                    },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = textPrimary,
                        fontSize = dynamicFontSize,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.6.sp,
                        textAlign = TextAlign.Center
                    ),
                    cursorBrush = SolidColor(accentColor),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    decorationBox = { innerField ->
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            if (formattedDialInput.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.dialpad_placeholder),
                                    color = textSecondary.copy(alpha = 0.52f),
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Normal,
                                    textAlign = TextAlign.Center
                                )
                            }
                            innerField()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialpad_input_display")
                )

                Spacer(modifier = Modifier.height(if (isCompactHeight) 4.dp else 10.dp))

                // Utility Action Row: Paste, Copy, and Add Contact
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = pillBgColor.copy(alpha = 0.8f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clipText = cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                                val cleaned = clipText.filter {
                                    it.isDigit() || it == '+' || it == '*' || it == '#'
                                }
                                if (cleaned.isNotEmpty()) {
                                    onPasteText(cleaned)
                                }
                            }
                            .testTag("dialpad_paste_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentPaste,
                                contentDescription = stringResource(R.string.dialpad_action_paste),
                                tint = textSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = stringResource(R.string.dialpad_action_paste),
                                color = textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = dialInput.isNotEmpty(),
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(120))
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Phone Number", dialInput))
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("dialpad_copy_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = stringResource(R.string.dialpad_action_copy),
                                    tint = accentColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            if (onAddContactClick != null) {
                                Surface(
                                    color = accentColor.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                            onAddContactClick()
                                        }
                                        .testTag("dialpad_add_contact_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.PersonAdd,
                                            contentDescription = stringResource(R.string.dialpad_action_add_contact),
                                            tint = accentColor,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.dialpad_action_add_contact),
                                            color = accentColor,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (dialInput.isNotEmpty() && liveMatchCount > 0) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "$liveMatchCount matching contact/call result${if (liveMatchCount == 1) "" else "s"}",
                        color = accentColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.testTag("dialpad_live_search_status")
                    )
                }
            }

            // Elevated ColorOS-inspired Keypad Deck containing the 3-column Grid
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(
                        elevation = 20.dp,
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                        ambientColor = Color.Black.copy(alpha = 0.10f),
                        spotColor = Color.Black.copy(alpha = 0.18f)
                    )
                    .border(
                        width = if (isGlassSheet) 1.dp else 0.6.dp,
                        color = if (isGlassSheet) {
                            Color.White.copy(alpha = 0.42f)
                        } else {
                            colorScheme.outline.copy(alpha = 0.45f)
                        },
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                    )
                    .testTag("dialpad_sheet"),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = deckSurfaceColor,
                tonalElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            top = if (isCompactHeight) 8.dp else 14.dp,
                            bottom = if (isCompactHeight) 10.dp else 18.dp
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // 3x4 Grid Layout for 0-9, *, and #
                    DialPadGrid(
                        speedDialEntries = speedDialEntries,
                        onDigitClick = onDigitClick,
                        onSpeedDialLongPress = onSpeedDialLongPress,
                        verticalSpacing = if (isCompactHeight) 2.dp else 6.dp,
                        maxKeyHeight = if (isCompactHeight) 48.dp else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 480.dp)
                    )

                    Spacer(modifier = Modifier.height(if (isCompactHeight) 4.dp else 10.dp))

                    // Bottom Control Row: Hide Keypad (Left), Emerald Call Button (Center), Backspace (Right)
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 480.dp)
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val isCompactWidth = maxWidth < 340.dp
                        val callSlotHeight = when {
                            isCompactHeight -> 58.dp
                            isCompactWidth -> 74.dp
                            else -> 84.dp
                        }
                        val callVisualWidth = if (isCompactWidth || isCompactHeight) 78.dp else 92.dp
                        val callVisualHeight = when {
                            isCompactHeight -> 50.dp
                            isCompactWidth -> 54.dp
                            else -> 62.dp
                        }
                        val callIconSize = if (isCompactWidth || isCompactHeight) 26.dp else 30.dp

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Left: Optional Hide/Collapse Keypad Button
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(callSlotHeight),
                                contentAlignment = Alignment.Center
                            ) {
                                if (onCollapseDialPad != null) {
                                    val hideLabel = stringResource(R.string.dialpad_action_hide)
                                    val collapseInteraction = remember { MutableInteractionSource() }
                                    val collapseRipple = rememberColorOsDialPadRipple(
                                        color = lerp(accentColor, textPrimary, 0.45f),
                                        maxAlpha = if (colorScheme.surface.luminance() < 0.5f) 0.24f else 0.16f,
                                        enabled = personalization.animations.microInteractionsEnabled
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .semantics { contentDescription = hideLabel }
                                            .clickable(
                                                interactionSource = collapseInteraction,
                                                indication = collapseRipple,
                                                role = Role.Button
                                            ) {
                                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                                onCollapseDialPad()
                                            }
                                            .testTag("dialpad_collapse_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        TenDotKeypadIcon(tint = textPrimary)
                                    }
                                }
                            }

                            // Center: Signature ColorOS Call Button
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(callSlotHeight),
                                contentAlignment = Alignment.Center
                            ) {
                                val callInteraction = remember { MutableInteractionSource() }
                                val coroutineScope = rememberCoroutineScope()
                                val callScaleAnim = remember { Animatable(1f) }
                                val callLabel = stringResource(R.string.action_call)
                                val callRipple = rememberColorOsDialPadRipple(
                                    color = accentColor,
                                    maxAlpha = 0.22f,
                                    enabled = personalization.animations.microInteractionsEnabled
                                )

                                val selectedCallButtonStyle = personalization.homeDialer.callButtonStyle
                                val isPhotoCallButton = selectedCallButtonStyle == DialpadCallButtonStyle.DEVASHISH_PHOTO
                                Box(
                                    modifier = Modifier
                                        .height(callSlotHeight)
                                        .widthIn(min = callVisualWidth)
                                        .scale(callScaleAnim.value)
                                        .clip(
                                            if (isPhotoCallButton) RoundedCornerShape(16.dp)
                                            else RoundedCornerShape(callVisualHeight / 2)
                                        )
                                        .clickable(
                                            interactionSource = callInteraction,
                                            indication = callRipple,
                                            role = Role.Button,
                                            onClickLabel = callLabel
                                        ) {
                                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                            coroutineScope.launch {
                                                callScaleAnim.snapTo(1f)
                                                callScaleAnim.animateTo(
                                                    targetValue = 1.08f,
                                                    animationSpec = spring(
                                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                                        stiffness = Spring.StiffnessHigh
                                                    )
                                                )
                                                callScaleAnim.animateTo(
                                                    targetValue = 1.0f,
                                                    animationSpec = tween(durationMillis = 120)
                                                )
                                            }
                                            onCallClick()
                                        }
                                        .testTag("dialpad_call_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    DialpadCallButtonVisual(
                                        style = selectedCallButtonStyle,
                                        config = personalization,
                                        modifier = if (isPhotoCallButton) {
                                            Modifier.size(width = callVisualWidth, height = callSlotHeight)
                                        } else {
                                            Modifier.size(width = callVisualWidth, height = callVisualHeight)
                                        },
                                        iconSize = callIconSize,
                                        contentDescription = callLabel
                                    )
                                }
                            }

                            // Right: Backspace (Tap = delete 1, Long-press = clear all)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(callSlotHeight),
                                contentAlignment = Alignment.Center
                            ) {
                                val backspaceLabel = stringResource(R.string.dialpad_action_backspace)
                                val backspaceInteraction = remember { MutableInteractionSource() }
                                val backspaceRipple = rememberColorOsDialPadRipple(
                                    color = lerp(accentColor, textPrimary, 0.45f),
                                    maxAlpha = if (colorScheme.surface.luminance() < 0.5f) 0.24f else 0.16f,
                                    enabled = personalization.animations.microInteractionsEnabled
                                )
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .semantics { contentDescription = backspaceLabel }
                                        .combinedClickable(
                                            interactionSource = backspaceInteraction,
                                            indication = backspaceRipple,
                                            role = Role.Button,
                                            onClick = {
                                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                                onBackspace()
                                            },
                                            onLongClick = {
                                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                                onClearAll()
                                            }
                                        )
                                        .testTag("dialpad_backspace_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    OutlinedBackspaceIcon(
                                        tint = if (dialInput.isNotEmpty()) {
                                            textSecondary.copy(alpha = 0.78f)
                                        } else {
                                            textSecondary.copy(alpha = 0.45f)
                                        },
                                        crossTint = deckSurfaceColor
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Reusable 3-column Compose [LazyVerticalGrid] rendering keys 0-9, *, and # with ColorOS-inspired
 * styling, spring press feedback, T9 letter sub-labels, voicemail icon, and speed-dial badges.
 */
@Composable
fun DialPadGrid(
    speedDialEntries: Map<Int, SpeedDialEntry> = emptyMap(),
    onDigitClick: (Char) -> Unit,
    onSpeedDialLongPress: (Int) -> Unit = {},
    horizontalSpacing: Dp = 12.dp,
    verticalSpacing: Dp = 6.dp,
    maxKeyHeight: Dp? = null,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val personalization = LocalPersonalizationConfig.current
    val colorScheme = MaterialTheme.colorScheme
    val preferredKeyHeight = (62f * personalization.homeDialer.dialpadButtonSize.multiplier).dp
    val keyHeight = (if (maxKeyHeight != null) minOf(preferredKeyHeight, maxKeyHeight) else preferredKeyHeight)
        .coerceAtLeast(48.dp)
    val totalGridHeight = (keyHeight * 4) + (verticalSpacing * 3) + 4.dp

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        userScrollEnabled = false,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        modifier = modifier
            .fillMaxWidth()
            .height(totalGridHeight)
            .testTag("dialpad_grid")
    ) {
        items(
            items = StandardDialPadKeys,
            key = { it.digit }
        ) { keySpec ->
            val numericDigit = keySpec.digit.toIntOrNull()?.takeIf { it in 1..9 }
            val assignedSpeedDial = numericDigit?.let { speedDialEntries[it] }
            DialPadGridKey(
                keySpec = keySpec,
                keyHeight = keyHeight,
                showVoicemailIcon = keySpec.isVoicemailKey && assignedSpeedDial == null,
                speedDialLabel = assignedSpeedDial?.shortDialPadLabel,
                textPrimary = colorScheme.onSurface,
                textSecondary = colorScheme.onSurfaceVariant,
                pressHighlightColor = colorScheme.surfaceVariant,
                onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDigitClick(keySpec.digit.first())
                },
                onLongClick = when {
                    numericDigit != null -> {
                        {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSpeedDialLongPress(numericDigit)
                        }
                    }
                    keySpec.longPressChar != null -> {
                        {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onDigitClick(keySpec.longPressChar)
                        }
                    }
                    else -> null
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DialPadGridKey(
    keySpec: DialPadKeySpec,
    keyHeight: Dp,
    showVoicemailIcon: Boolean,
    speedDialLabel: String?,
    textPrimary: Color,
    textSecondary: Color,
    pressHighlightColor: Color,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val personalization = LocalPersonalizationConfig.current
    val homeDialer = personalization.homeDialer
    val colorScheme = MaterialTheme.colorScheme
    val isDarkSurface = colorScheme.surface.luminance() < 0.5f
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && personalization.animations.microInteractionsEnabled) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "dial_grid_key_scale_${keySpec.digit}"
    )
    val keyShape = remember(homeDialer.dialpadButtonShape, keyHeight) {
        PersonalizationManager.shapeFor(homeDialer.dialpadButtonShape, keyHeight.value)
    }
    val restingBg = when (homeDialer.dialpadButtonStyle) {
        DialpadButtonVisualStyle.CLEAN_SOLID -> Color.Transparent
        DialpadButtonVisualStyle.LIQUID_GLASS -> Color.White.copy(alpha = 0.14f)
        DialpadButtonVisualStyle.OUTLINED_GLOW -> Color.Transparent
        DialpadButtonVisualStyle.SOFT_TINT -> pressHighlightColor.copy(alpha = 0.58f)
    }
    val pressedBgTint = pressHighlightColor.copy(alpha = if (isDarkSurface) 0.42f else 0.46f)
    val bgColor by animateColorAsState(
        targetValue = if (isPressed) pressedBgTint else restingBg,
        animationSpec = tween(durationMillis = 100),
        label = "dial_grid_key_bg_${keySpec.digit}"
    )
    val accentColor = when {
        homeDialer.useCustomDialerAccent -> homeDialer.customDialpadAccentColor
        personalization.useCustomColors -> personalization.primaryColor
        else -> colorScheme.primary
    }
    val accentBorder = when {
        homeDialer.useCustomDialerAccent -> homeDialer.customDialpadAccentColor.copy(alpha = 0.60f)
        personalization.useCustomColors -> personalization.primaryColor.copy(alpha = 0.55f)
        else -> colorScheme.secondary.copy(alpha = 0.55f)
    }
    val rippleColor = remember(accentColor, textPrimary, isDarkSurface) {
        lerp(accentColor, textPrimary, if (isDarkSurface) 0.36f else 0.46f)
    }
    val expandDurationMs = remember(personalization.animations) {
        PersonalizationManager.resolveDurationMs(240, personalization.animations).coerceAtLeast(100)
    }
    val fadeDurationMs = remember(personalization.animations) {
        PersonalizationManager.resolveDurationMs(210, personalization.animations).coerceAtLeast(90)
    }
    val keyRipple = rememberColorOsDialPadRipple(
        color = rippleColor,
        maxAlpha = if (isDarkSurface) 0.24f else 0.17f,
        expandDurationMillis = expandDurationMs,
        fadeDurationMillis = fadeDurationMs,
        enabled = personalization.animations.microInteractionsEnabled
    )

    val a11yDescription = if (keySpec.letters.isNotEmpty()) {
        stringResource(R.string.dialpad_a11y_key_with_letters, keySpec.digit, keySpec.letters)
    } else {
        stringResource(R.string.dialpad_a11y_key, keySpec.digit)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(keyHeight.coerceAtLeast(48.dp))
            .scale(scale)
            .clip(keyShape)
            .background(bgColor)
            .let { base ->
                when (homeDialer.dialpadButtonStyle) {
                    DialpadButtonVisualStyle.LIQUID_GLASS ->
                        base.border(0.8.dp, Color.White.copy(alpha = 0.34f), keyShape)
                    DialpadButtonVisualStyle.OUTLINED_GLOW ->
                        base.border(1.1.dp, accentBorder, keyShape)
                    else -> base
                }
            }
            .semantics(mergeDescendants = true) {
                contentDescription = a11yDescription
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = keyRipple,
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("dial_key_${keySpec.digit}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = keySpec.digit,
            color = textPrimary,
            fontSize = 30.sp,
            fontWeight = FontWeight.Normal,
            lineHeight = 32.sp
        )
        if (!speedDialLabel.isNullOrBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .testTag("dial_key_speed_dial_badge_${keySpec.digit}")
            ) {
                Box(
                    modifier = Modifier
                        .size(4.5.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = speedDialLabel,
                    color = accentColor,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 12.sp
                )
            }
        } else if (showVoicemailIcon) {
            Spacer(modifier = Modifier.height(2.dp))
            VoicemailReelIcon(tint = textSecondary)
        } else if (keySpec.letters.isNotEmpty()) {
            Text(
                text = keySpec.letters,
                color = textSecondary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.8.sp,
                lineHeight = 12.sp
            )
        } else {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun DialPadScreenPreview() {
    MyApplicationTheme {
        DialPadScreen(
            dialInput = "+15550199",
            formattedDialInput = "+1 555-0199",
            simStatusLabel = "SIM 1",
            liveMatchCount = 2,
            onDigitClick = {},
            onBackspace = {},
            onClearAll = {},
            onCallClick = {},
            onAddContactClick = {},
            onCollapseDialPad = {}
        )
    }
}
