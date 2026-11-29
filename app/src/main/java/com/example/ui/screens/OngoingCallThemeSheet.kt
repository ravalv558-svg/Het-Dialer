package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CallScreenWallpaperManager
import com.example.data.OngoingCallThemePreset
import com.example.model.OngoingButtonVisualStyle
import com.example.model.WaveformAccentStyle
import com.example.ui.components.CallScreenWallpaperBackdrop
import com.example.ui.theme.ColorOsRed
import com.example.ui.theme.ColorOsWhite

/**
 * Clean ongoing-call theme selection sheet opened from ActiveCallScreen's "More" menu.
 * Uses HET Dialer's translucent dark glass aesthetic, provides an interactive live preview,
 * keeps all themes completely ad-free, and persists the applied theme across restarts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallThemeSwitcherSheet(
    callerHeading: String,
    activeThemeId: String,
    onApplyTheme: (OngoingCallThemePreset) -> Unit,
    onDismiss: () -> Unit
) {
    val themes = CallScreenWallpaperManager.ONGOING_CALL_THEMES
    var previewPreset by remember(activeThemeId) {
        mutableStateOf(CallScreenWallpaperManager.findOngoingCallTheme(activeThemeId))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF19132B).copy(alpha = 0.98f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 20.dp)
                .testTag("call_theme_switcher_sheet")
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(previewPreset.accentColor.copy(alpha = 0.22f))
                            .border(1.dp, previewPreset.accentColor.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Palette,
                            contentDescription = "Call Theme",
                            tint = ColorOsWhite,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Call Theme",
                            color = ColorOsWhite,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Preview & apply ongoing call backdrop and glass buttons",
                            color = Color(0xFFC5BED6),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Live Theme Preview Frame
            CallThemeLivePreviewCard(
                callerHeading = callerHeading,
                preset = previewPreset,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .testTag("call_theme_live_preview")
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Available Call Themes",
                color = Color(0xFFDAD4EA),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Theme Picker Carousel
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(themes, key = { it.id }) { preset ->
                    val isSelected = preset.id == previewPreset.id
                    val isCurrentlyApplied = preset.id == activeThemeId
                    CallThemePresetTile(
                        preset = preset,
                        isSelected = isSelected,
                        isCurrentlyApplied = isCurrentlyApplied,
                        onClick = { previewPreset = preset }
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Action Buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        Color.White.copy(alpha = 0.24f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("call_theme_cancel_button")
                ) {
                    Text(
                        text = "Cancel",
                        color = ColorOsWhite,
                        fontWeight = FontWeight.Medium
                    )
                }

                Button(
                    onClick = { onApplyTheme(previewPreset) },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = previewPreset.accentColor,
                        contentColor = Color(0xFF0A0D14)
                    ),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                        .testTag("call_theme_apply_button")
                ) {
                    Text(
                        text = if (previewPreset.id == activeThemeId) {
                            "Keep Applied"
                        } else {
                            "Apply Theme"
                        },
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun CallThemeLivePreviewCard(
    callerHeading: String,
    preset: OngoingCallThemePreset,
    modifier: Modifier = Modifier
) {
    val buttonFill = when (preset.buttonStyle) {
        OngoingButtonVisualStyle.DEFAULT_PURPLE_GLASS -> Color(0xFF675A89).copy(alpha = 0.62f)
        OngoingButtonVisualStyle.LIQUID_GLASS -> Color(0xFF1E5D94).copy(alpha = 0.62f)
        OngoingButtonVisualStyle.FROSTED_SOLID -> Color.White.copy(alpha = 0.78f)
        OngoingButtonVisualStyle.NEON_RIM -> Color(0xFF1A2236).copy(alpha = 0.74f)
    }
    val buttonTint = if (preset.buttonStyle == OngoingButtonVisualStyle.FROSTED_SOLID) {
        Color(0xFF121824)
    } else {
        ColorOsWhite
    }
    val buttonBorder = if (preset.buttonStyle == OngoingButtonVisualStyle.NEON_RIM) {
        preset.accentColor.copy(alpha = 0.85f)
    } else {
        Color.White.copy(alpha = 0.30f)
    }
    val waveColors = when (preset.waveformAccentStyle) {
        WaveformAccentStyle.BLUE_CYAN -> listOf(Color(0xFF2979FF), Color(0xFF00E5FF))
        WaveformAccentStyle.AURORA_SPECTRUM -> listOf(Color(0xFF00E5FF), Color(0xFFB388FF))
        WaveformAccentStyle.MATCH_THEME_ACCENT -> listOf(preset.accentColor, Color.White.copy(alpha = 0.9f))
    }

    Box(
        modifier = modifier
            .height(176.dp)
            .clip(RoundedCornerShape(22.dp))
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.18f),
                shape = RoundedCornerShape(22.dp)
            )
    ) {
        CallScreenWallpaperBackdrop(overrideConfig = preset.wallpaperConfig) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = callerHeading.ifBlank { "Sophia" },
                            color = ColorOsWhite,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "HD Vo5G  01:24",
                            color = Color(0xFFE0DAEE),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Surface(
                        color = Color.Black.copy(alpha = 0.36f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = preset.title,
                            color = ColorOsWhite,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag("call_theme_preview_title")
                        )
                    }
                }

                // Miniature Live Voice Waveform Preview
                Row(
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val heights = listOf(10, 18, 28, 22, 30, 16, 24, 12)
                    heights.forEach { barH ->
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .height(barH.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Brush.verticalGradient(waveColors))
                        )
                    }
                }

                // Miniature Ongoing Call Control Strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        Icons.Outlined.MicOff,
                        Icons.Filled.Pause,
                        Icons.AutoMirrored.Filled.VolumeUp,
                        Icons.Filled.MoreVert
                    ).forEach { icon ->
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(buttonFill)
                                .border(1.dp, buttonBorder, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = buttonTint,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(64.dp)
                            .height(34.dp)
                            .clip(RoundedCornerShape(50))
                            .background(ColorOsRed),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CallEnd,
                            contentDescription = null,
                            tint = ColorOsWhite,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CallThemePresetTile(
    preset: OngoingCallThemePreset,
    isSelected: Boolean,
    isCurrentlyApplied: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(138.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (isSelected) {
                    Color.White.copy(alpha = 0.14f)
                } else {
                    Color.White.copy(alpha = 0.06f)
                }
            )
            .border(
                width = if (isSelected) 1.6.dp else 0.8.dp,
                color = if (isSelected) preset.accentColor else Color.White.copy(alpha = 0.16f),
                shape = RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onClick)
            .padding(12.dp)
            .testTag("call_theme_option_${preset.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(preset.swatchColors))
                    .border(1.dp, Color.White.copy(alpha = 0.32f), CircleShape)
            )
            if (isSelected || isCurrentlyApplied) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSelected) preset.accentColor else Color.White.copy(alpha = 0.22f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = if (isCurrentlyApplied) "Applied" else "Selected",
                        tint = ColorOsWhite,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        Text(
            text = preset.title,
            color = ColorOsWhite,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (isCurrentlyApplied) "Active · ${preset.buttonStyle.label}" else preset.buttonStyle.label,
            color = Color(0xFFBDB6D0),
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
