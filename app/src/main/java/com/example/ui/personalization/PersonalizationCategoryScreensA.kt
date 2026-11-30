package com.example.ui.personalization

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CallScreenWallpaperManager
import com.example.data.CallWallpaperType
import com.example.data.PersonalizationManager
import com.example.model.AppBackgroundStyle
import com.example.model.ButtonShapeStyle
import com.example.model.ButtonSizeScale
import com.example.model.CallDirectionIconStyle
import com.example.model.CallHistoryLayoutStyle
import com.example.model.ContactHeaderStyle
import com.example.model.DialpadButtonVisualStyle
import com.example.model.DialpadCallButtonStyle
import com.example.model.IncomingCallLayoutStyle
import com.example.model.OutgoingCallLayoutStyle
import com.example.model.PersonalizationConfig
import com.example.ui.components.DialpadCallButtonVisual
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class ActiveColorTarget(val label: String) {
    PRIMARY("Primary Color"),
    SECONDARY("Secondary Color"),
    ACCENT("Accent Color"),
    TEXT("Text Color"),
    MISSED_CALL("Missed Call Highlight"),
    DIALPAD_ACCENT("Dial Pad Accent Color"),
    CALL_BUTTON_ACCENT("Call Button Color")
}

@Composable
fun HomeDialerCategoryContent(
    config: PersonalizationConfig,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var activeColorTarget by remember { mutableStateOf<ActiveColorTarget?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val result = PersonalizationManager.importAppBackgroundPhotoUriAsync(context, uri)
                result.onSuccess { persistedUri ->
                    PersonalizationManager.updateDraft {
                        it.copy(
                            homeDialer = it.homeDialer.copy(
                                backgroundStyle = AppBackgroundStyle.CUSTOM_PHOTO,
                                customBackgroundPhotoUri = persistedUri
                            )
                        )
                    }
                    onShowMessage("Background photo updated in preview")
                }.onFailure { err ->
                    onShowMessage(err.localizedMessage ?: "Failed to load selected photo")
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PersonalizationLiveThemePreviewCard(
            config = config,
            initialMode = PreviewMode.DIALER,
            showCustomizeButton = false
        )

        CallButtonStyleSectionCard(
            config = config,
            onShowMessage = onShowMessage
        )

        DialpadCustomAccentSectionCard(
            config = config,
            onPickDialpadAccent = { activeColorTarget = ActiveColorTarget.DIALPAD_ACCENT },
            onPickCallButtonColor = { activeColorTarget = ActiveColorTarget.CALL_BUTTON_ACCENT },
            onShowMessage = onShowMessage
        )

        LiquidGlassCard(config = config) {
            Text(
                text = "App Background & Wallpaper",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(10.dp))
            LiquidGlassOptionSelector(
                title = "Background Style",
                options = AppBackgroundStyle.entries,
                selected = config.homeDialer.backgroundStyle,
                labelOf = { it.label },
                config = config,
                onSelect = { style ->
                    if (style == AppBackgroundStyle.CUSTOM_PHOTO &&
                        config.homeDialer.customBackgroundPhotoUri.isBlank()
                    ) {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    } else {
                        PersonalizationManager.updateDraft {
                            it.copy(homeDialer = it.homeDialer.copy(backgroundStyle = style))
                        }
                    }
                },
                testTagPrefix = "home_bg_style"
            )
            Spacer(modifier = Modifier.height(10.dp))
            LiquidGlassActionChip(
                label = if (config.homeDialer.customBackgroundPhotoUri.isNotBlank()) {
                    "Change Background Photo"
                } else {
                    "Pick Photo Wallpaper"
                },
                icon = Icons.Default.Image,
                config = config,
                onClick = {
                    photoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_pick_wallpaper_photo_btn")
            )
        }

        LiquidGlassCard(config = config) {
            Text(
                text = "Theme Color Palette",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            LiquidGlassToggleRow(
                title = "Enable Custom Theme Colors",
                subtitle = "Override default accent & surface tints with your palette",
                checked = config.useCustomColors,
                onCheckedChange = { enabled ->
                    PersonalizationManager.updateDraft { it.copy(useCustomColors = enabled) }
                },
                config = config,
                testTag = "toggle_use_custom_colors"
            )
            ColorSwatchRow(
                label = "Primary Color",
                color = config.primaryColor,
                onClick = { activeColorTarget = ActiveColorTarget.PRIMARY },
                testTag = "swatch_primary_color"
            )
            ColorSwatchRow(
                label = "Secondary Color",
                color = config.secondaryColor,
                onClick = { activeColorTarget = ActiveColorTarget.SECONDARY },
                testTag = "swatch_secondary_color"
            )
            ColorSwatchRow(
                label = "Accent Color",
                color = config.accentColor,
                onClick = { activeColorTarget = ActiveColorTarget.ACCENT },
                testTag = "swatch_accent_color"
            )
            LiquidGlassToggleRow(
                title = "Custom Text Color",
                subtitle = "Override primary text ink across lists and dialer",
                checked = config.useCustomTextColor,
                onCheckedChange = { enabled ->
                    PersonalizationManager.updateDraft { it.copy(useCustomTextColor = enabled) }
                },
                config = config,
                testTag = "toggle_custom_text_color"
            )
            if (config.useCustomTextColor) {
                ColorSwatchRow(
                    label = "Primary Text Color",
                    color = config.customTextColor,
                    onClick = { activeColorTarget = ActiveColorTarget.TEXT },
                    testTag = "swatch_text_color"
                )
            }
        }

        LiquidGlassCard(config = config) {
            Text(
                text = "Dialpad Keys & Sheet",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(10.dp))
            LiquidGlassOptionSelector(
                title = "Button Shape",
                options = ButtonShapeStyle.entries,
                selected = config.homeDialer.dialpadButtonShape,
                labelOf = { it.label },
                config = config,
                onSelect = { shape ->
                    PersonalizationManager.updateDraft {
                        it.copy(homeDialer = it.homeDialer.copy(dialpadButtonShape = shape))
                    }
                },
                testTagPrefix = "dialpad_shape"
            )
            Spacer(modifier = Modifier.height(12.dp))
            LiquidGlassOptionSelector(
                title = "Button Style",
                options = DialpadButtonVisualStyle.entries,
                selected = config.homeDialer.dialpadButtonStyle,
                labelOf = { it.label },
                config = config,
                onSelect = { style ->
                    PersonalizationManager.updateDraft {
                        it.copy(homeDialer = it.homeDialer.copy(dialpadButtonStyle = style))
                    }
                },
                testTagPrefix = "dialpad_style"
            )
            Spacer(modifier = Modifier.height(12.dp))
            LiquidGlassOptionSelector(
                title = "Button Size",
                options = ButtonSizeScale.entries,
                selected = config.homeDialer.dialpadButtonSize,
                labelOf = { it.label },
                config = config,
                onSelect = { scale ->
                    PersonalizationManager.updateDraft {
                        it.copy(homeDialer = it.homeDialer.copy(dialpadButtonSize = scale))
                    }
                },
                testTagPrefix = "dialpad_size"
            )
            Spacer(modifier = Modifier.height(10.dp))
            LiquidGlassToggleRow(
                title = "Liquid Glass Dialpad Sheet",
                subtitle = "Apply translucent frosted glass surface to the dialpad drawer",
                checked = config.homeDialer.dialpadGlassSheet,
                onCheckedChange = { enabled ->
                    PersonalizationManager.updateDraft {
                        it.copy(homeDialer = it.homeDialer.copy(dialpadGlassSheet = enabled))
                    }
                },
                config = config,
                testTag = "toggle_dialpad_glass_sheet"
            )
        }
    }

    activeColorTarget?.let { target ->
        val initial = when (target) {
            ActiveColorTarget.PRIMARY -> config.primaryColor
            ActiveColorTarget.SECONDARY -> config.secondaryColor
            ActiveColorTarget.ACCENT -> config.accentColor
            ActiveColorTarget.TEXT -> config.customTextColor
            ActiveColorTarget.MISSED_CALL -> config.missedCallColor
            ActiveColorTarget.DIALPAD_ACCENT -> config.homeDialer.customDialpadAccentColor
            ActiveColorTarget.CALL_BUTTON_ACCENT -> config.homeDialer.customCallButtonColor
        }
        LiquidGlassColorPickerDialog(
            title = "Pick ${target.label}",
            initialColor = initial,
            onDismiss = { activeColorTarget = null },
            onColorSelected = { picked ->
                val argb = picked.toArgb().toLong() and 0xFFFFFFFFL
                PersonalizationManager.updateDraft { current ->
                    when (target) {
                        ActiveColorTarget.PRIMARY -> current.copy(useCustomColors = true, primaryColorArgb = argb)
                        ActiveColorTarget.SECONDARY -> current.copy(useCustomColors = true, secondaryColorArgb = argb)
                        ActiveColorTarget.ACCENT -> current.copy(useCustomColors = true, accentColorArgb = argb)
                        ActiveColorTarget.TEXT -> current.copy(useCustomTextColor = true, textColorArgb = argb)
                        ActiveColorTarget.MISSED_CALL -> current.copy(
                            callHistory = current.callHistory.copy(missedCallColorArgb = argb)
                        )
                        ActiveColorTarget.DIALPAD_ACCENT -> current.copy(
                            homeDialer = current.homeDialer.copy(
                                useCustomDialerAccent = true,
                                customDialpadAccentArgb = argb
                            )
                        )
                        ActiveColorTarget.CALL_BUTTON_ACCENT -> current.copy(
                            homeDialer = current.homeDialer.copy(
                                useCustomDialerAccent = true,
                                customCallButtonColorArgb = argb
                            )
                        )
                    }
                }
                activeColorTarget = null
            }
        )
    }
}

@Composable
private fun DialpadCustomAccentSectionCard(
    config: PersonalizationConfig,
    onPickDialpadAccent: () -> Unit,
    onPickCallButtonColor: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isDark = isPersonalizationDark(config)
    val quickSwatches = remember {
        listOf(
            0xFF12C43CL, // Classic Green
            0xFF0A84FFL, // Ocean Blue
            0xFF8B5CF6L, // Royal Violet
            0xFFFF6B57L, // Sunset Coral
            0xFFE11D48L, // Rose Crimson
            0xFFF59E0BL, // Warm Amber Gold
            0xFF06B6D4L, // Arctic Cyan
            0xFFEC4899L  // Neon Magenta
        )
    }

    LiquidGlassCard(
        config = config,
        highlightAccent = if (config.homeDialer.useCustomDialerAccent) {
            config.homeDialer.customCallButtonColor
        } else {
            Color(0xFF12C43C)
        },
        modifier = Modifier.testTag("dialpad_custom_accent_section")
    ) {
        Text(
            text = "Custom Dial Pad & Call Button Accent",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "Pick any color for your dial pad highlights and call button",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        LiquidGlassToggleRow(
            title = "Use Custom Dialer Accent",
            subtitle = "Tint dial pad accents & call button with your chosen color",
            checked = config.homeDialer.useCustomDialerAccent,
            onCheckedChange = { enabled ->
                PersonalizationManager.updateDraft {
                    it.copy(homeDialer = it.homeDialer.copy(useCustomDialerAccent = enabled))
                }
            },
            config = config,
            testTag = "toggle_custom_dialer_accent"
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Quick vibrant swatch strip (applies to both dialpad & call button together for 1-tap styling)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            quickSwatches.forEachIndexed { idx, argb ->
                val swatchColor = Color(argb)
                val isSelected = config.homeDialer.useCustomDialerAccent &&
                    config.homeDialer.customCallButtonColorArgb == argb
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(swatchColor)
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) {
                                if (isDark) Color.White else Color(0xFF0E1726)
                            } else {
                                Color.White.copy(alpha = 0.55f)
                            },
                            shape = androidx.compose.foundation.shape.CircleShape
                        )
                        .clickable {
                            PersonalizationManager.updateDraft {
                                it.copy(
                                    homeDialer = it.homeDialer.copy(
                                        useCustomDialerAccent = true,
                                        customDialpadAccentArgb = argb,
                                        customCallButtonColorArgb = argb
                                    )
                                )
                            }
                        }
                        .testTag("dialpad_quick_accent_swatch_$idx"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected accent color",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        ColorSwatchRow(
            label = "Dial Pad Accent Color",
            color = config.homeDialer.customDialpadAccentColor,
            onClick = onPickDialpadAccent,
            testTag = "swatch_dialpad_accent_color"
        )
        ColorSwatchRow(
            label = "Call Button Color",
            color = config.homeDialer.customCallButtonColor,
            onClick = onPickCallButtonColor,
            testTag = "swatch_call_button_color"
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LiquidGlassActionChip(
                label = "Classic Green",
                icon = Icons.Default.Refresh,
                config = config,
                isPrimary = false,
                onClick = {
                    val resetConfig = PersonalizationManager.draftConfig.value.copy(
                        homeDialer = PersonalizationManager.draftConfig.value.homeDialer.copy(
                            useCustomDialerAccent = false,
                            customDialpadAccentArgb = 0xFF12C43CL,
                            customCallButtonColorArgb = 0xFF12C43CL
                        )
                    )
                    PersonalizationManager.updateDraft { resetConfig }
                    coroutineScope.launch {
                        PersonalizationManager.applyEverywhereAsync(context, resetConfig)
                        onShowMessage("Dial pad & call button restored to Classic Green")
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("dialpad_accent_reset_btn")
            )
            LiquidGlassActionChip(
                label = "Apply Accent",
                icon = Icons.Default.CheckCircle,
                config = config,
                isPrimary = true,
                onClick = {
                    val target = PersonalizationManager.draftConfig.value
                    coroutineScope.launch {
                        PersonalizationManager.applyEverywhereAsync(context, target)
                        onShowMessage("Custom dial pad & call button accent applied")
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("dialpad_accent_apply_btn")
            )
        }
    }
}

@Composable
private fun CallButtonStyleSectionCard(
    config: PersonalizationConfig,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isDark = isPersonalizationDark(config)
    val selectedStyle = config.homeDialer.callButtonStyle
    val accent = if (config.useCustomColors) config.primaryColor else Color(0xFF0A84FF)

    LiquidGlassCard(
        config = config,
        highlightAccent = accent,
        modifier = Modifier.testTag("call_button_style_section")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Call Button Style",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("call_button_style_section_title")
                )
                Text(
                    text = "Preview, choose & apply your dialpad call button",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = if (isDark) 0.24f else 0.12f))
                    .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("call_button_all_free_badge")
            ) {
                Text(
                    text = "All Free",
                    color = if (isDark) Color(0xFF93D5FF) else accent,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Live Selected Style Preview Stage
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(
                    if (isDark) Color(0xFF0A1526).copy(alpha = 0.72f)
                    else Color(0xFFEAF3FC).copy(alpha = 0.85f)
                )
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = if (isDark) 0.16f else 0.75f),
                    shape = RoundedCornerShape(18.dp)
                )
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("call_button_selected_preview_stage"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = if (selectedStyle == DialpadCallButtonStyle.CLASSIC_PHONE) {
                        "SELECTED PREVIEW · DEFAULT"
                    } else {
                        "SELECTED PREVIEW"
                    },
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.9.sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = selectedStyle.label,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("call_button_selected_label")
                )
                Text(
                    text = selectedStyle.subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            DialpadCallButtonVisual(
                style = selectedStyle,
                config = config,
                modifier = Modifier.size(
                    width = 88.dp,
                    height = if (selectedStyle == DialpadCallButtonStyle.DEVASHISH_PHOTO) 62.dp else 54.dp
                ),
                iconSize = 26.dp,
                contentDescription = "Selected ${selectedStyle.label} preview"
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 2-Column Style Picker Grid
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DialpadCallButtonStyle.entries.chunked(2).forEach { rowStyles ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowStyles.forEach { style ->
                        val isSelected = style == selectedStyle
                        val cardBg = when {
                            isSelected -> accent.copy(alpha = if (isDark) 0.24f else 0.12f)
                            isDark -> Color.White.copy(alpha = 0.05f)
                            else -> Color.White.copy(alpha = 0.72f)
                        }
                        val cardBorder = if (isSelected) {
                            accent
                        } else {
                            Color.White.copy(alpha = if (isDark) 0.14f else 0.70f)
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(cardBg)
                                .border(
                                    width = if (isSelected) 1.8.dp else 1.dp,
                                    color = cardBorder,
                                    shape = RoundedCornerShape(18.dp)
                                )
                                .clickable {
                                    PersonalizationManager.updateDraft {
                                        it.copy(homeDialer = it.homeDialer.copy(callButtonStyle = style))
                                    }
                                }
                                .padding(10.dp)
                                .testTag("call_button_style_option_${style.name.lowercase()}"),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                            ) {
                                DialpadCallButtonVisual(
                                    style = style,
                                    config = config,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(
                                            width = 76.dp,
                                            height = if (style == DialpadCallButtonStyle.DEVASHISH_PHOTO) 46.dp else 42.dp
                                        ),
                                    iconSize = 20.dp,
                                    contentDescription = null
                                )
                                if (style == DialpadCallButtonStyle.CLASSIC_PHONE) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(accent.copy(alpha = if (isDark) 0.28f else 0.14f))
                                            .border(
                                                width = 0.8.dp,
                                                color = accent.copy(alpha = 0.45f),
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                            .testTag("call_button_default_badge")
                                    ) {
                                        Text(
                                            text = "Default",
                                            color = if (isDark) Color(0xFF93D5FF) else accent,
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(20.dp)
                                            .clip(androidx.compose.foundation.shape.CircleShape)
                                            .background(accent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Selected",
                                            tint = Color.White,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = style.label,
                                color = if (isSelected) {
                                    if (isDark) Color(0xFF93D5FF) else accent
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                fontSize = 12.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = style.subtitle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (rowStyles.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Apply & Reset to Default actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LiquidGlassActionChip(
                label = "Reset Default",
                icon = Icons.Default.Refresh,
                config = config,
                isPrimary = false,
                onClick = {
                    val currentApplied = PersonalizationManager.appliedConfig.value
                    val resetApplied = currentApplied.copy(
                        homeDialer = currentApplied.homeDialer.copy(
                            callButtonStyle = DialpadCallButtonStyle.CLASSIC_PHONE,
                            useCustomDialerAccent = false
                        )
                    )
                    PersonalizationManager.updateDraft {
                        it.copy(
                            homeDialer = it.homeDialer.copy(
                                callButtonStyle = DialpadCallButtonStyle.CLASSIC_PHONE,
                                useCustomDialerAccent = false
                            )
                        )
                    }
                    coroutineScope.launch {
                        PersonalizationManager.applyEverywhereAsync(context, resetApplied)
                        onShowMessage("Call button reset to Classic Phone")
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("call_button_reset_btn")
            )
            LiquidGlassActionChip(
                label = "Apply Style",
                icon = Icons.Default.CheckCircle,
                config = config,
                isPrimary = true,
                onClick = {
                    val appliedLabel = selectedStyle.label
                    val targetConfig = PersonalizationManager.draftConfig.value.copy(
                        homeDialer = PersonalizationManager.draftConfig.value.homeDialer.copy(
                            callButtonStyle = selectedStyle
                        )
                    )
                    coroutineScope.launch {
                        PersonalizationManager.applyEverywhereAsync(context, targetConfig)
                        onShowMessage("Applied $appliedLabel call button")
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("call_button_apply_btn")
            )
        }
    }
}

@Composable
fun ContactsCategoryContent(config: PersonalizationConfig) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PersonalizationLiveThemePreviewCard(
            config = config,
            initialMode = PreviewMode.CONTACTS,
            showCustomizeButton = false
        )

        LiquidGlassCard(config = config) {
            LiquidGlassOptionSelector(
                title = "Contact Avatar Shape",
                options = ButtonShapeStyle.entries,
                selected = config.contacts.avatarShape,
                labelOf = { it.label },
                config = config,
                onSelect = { shape ->
                    PersonalizationManager.updateDraft {
                        it.copy(contacts = it.contacts.copy(avatarShape = shape))
                    }
                },
                testTagPrefix = "contacts_avatar_shape"
            )
            Spacer(modifier = Modifier.height(14.dp))
            LiquidGlassSliderRow(
                title = "Card Corner Radius",
                valueLabel = "${config.contacts.cardCornerRadiusDp.roundToInt()} dp",
                value = config.contacts.cardCornerRadiusDp,
                valueRange = 8f..32f,
                onValueChange = { v ->
                    PersonalizationManager.updateDraft {
                        it.copy(contacts = it.contacts.copy(cardCornerRadiusDp = v))
                    }
                },
                config = config,
                sliderTestTag = "contacts_corner_slider"
            )
            Spacer(modifier = Modifier.height(10.dp))
            LiquidGlassOptionSelector(
                title = "Contact Profile Header Style",
                options = ContactHeaderStyle.entries,
                selected = config.contacts.profileHeaderStyle,
                labelOf = { it.label },
                config = config,
                onSelect = { header ->
                    PersonalizationManager.updateDraft {
                        it.copy(contacts = it.contacts.copy(profileHeaderStyle = header))
                    }
                },
                testTagPrefix = "contacts_header_style"
            )
            Spacer(modifier = Modifier.height(10.dp))
            LiquidGlassToggleRow(
                title = "Show Company & Job Subtitle",
                subtitle = "Display organization details under contact names",
                checked = config.contacts.showCompanySubtitle,
                onCheckedChange = { enabled ->
                    PersonalizationManager.updateDraft {
                        it.copy(contacts = it.contacts.copy(showCompanySubtitle = enabled))
                    }
                },
                config = config,
                testTag = "toggle_contacts_subtitle"
            )
            LiquidGlassToggleRow(
                title = "Luminous Avatar Rim",
                subtitle = "Add a subtle glass accent ring around contact avatars",
                checked = config.contacts.showAvatarGlowRing,
                onCheckedChange = { enabled ->
                    PersonalizationManager.updateDraft {
                        it.copy(contacts = it.contacts.copy(showAvatarGlowRing = enabled))
                    }
                },
                config = config,
                testTag = "toggle_contacts_avatar_ring"
            )
        }
    }
}

@Composable
fun CallHistoryCategoryContent(config: PersonalizationConfig) {
    var showMissedPicker by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PersonalizationLiveThemePreviewCard(
            config = config,
            initialMode = PreviewMode.HISTORY,
            showCustomizeButton = false
        )

        LiquidGlassCard(config = config) {
            LiquidGlassOptionSelector(
                title = "Call History Layout",
                options = CallHistoryLayoutStyle.entries,
                selected = config.callHistory.layoutStyle,
                labelOf = { it.label },
                config = config,
                onSelect = { style ->
                    PersonalizationManager.updateDraft {
                        it.copy(callHistory = it.callHistory.copy(layoutStyle = style))
                    }
                },
                testTagPrefix = "history_layout"
            )
            Spacer(modifier = Modifier.height(12.dp))
            LiquidGlassOptionSelector(
                title = "Direction Icon Style",
                options = CallDirectionIconStyle.entries,
                selected = config.callHistory.directionIconStyle,
                labelOf = { it.label },
                config = config,
                onSelect = { iconStyle ->
                    PersonalizationManager.updateDraft {
                        it.copy(callHistory = it.callHistory.copy(directionIconStyle = iconStyle))
                    }
                },
                testTagPrefix = "history_dir_style"
            )
            Spacer(modifier = Modifier.height(12.dp))
            LiquidGlassSliderRow(
                title = "Row Card Radius",
                valueLabel = "${config.callHistory.rowCornerRadiusDp.roundToInt()} dp",
                value = config.callHistory.rowCornerRadiusDp,
                valueRange = 8f..28f,
                onValueChange = { v ->
                    PersonalizationManager.updateDraft {
                        it.copy(callHistory = it.callHistory.copy(rowCornerRadiusDp = v))
                    }
                },
                config = config,
                sliderTestTag = "history_radius_slider"
            )
            LiquidGlassToggleRow(
                title = "Show VoLTE & HD Badges",
                subtitle = "Display carrier voice quality badges in call rows",
                checked = config.callHistory.showVoLteAndHdBadges,
                onCheckedChange = { enabled ->
                    PersonalizationManager.updateDraft {
                        it.copy(callHistory = it.callHistory.copy(showVoLteAndHdBadges = enabled))
                    }
                },
                config = config,
                testTag = "toggle_history_badges"
            )
            LiquidGlassToggleRow(
                title = "Show Call Duration",
                subtitle = "Append call duration next to number or location",
                checked = config.callHistory.showCallDuration,
                onCheckedChange = { enabled ->
                    PersonalizationManager.updateDraft {
                        it.copy(callHistory = it.callHistory.copy(showCallDuration = enabled))
                    }
                },
                config = config,
                testTag = "toggle_history_duration"
            )
            ColorSwatchRow(
                label = "Missed Call Color",
                color = config.missedCallColor,
                onClick = { showMissedPicker = true },
                testTag = "swatch_missed_call_color"
            )
        }
    }

    if (showMissedPicker) {
        LiquidGlassColorPickerDialog(
            title = "Missed Call Highlight Color",
            initialColor = config.missedCallColor,
            onDismiss = { showMissedPicker = false },
            onColorSelected = { picked ->
                val argb = picked.toArgb().toLong() and 0xFFFFFFFFL
                PersonalizationManager.updateDraft {
                    it.copy(callHistory = it.callHistory.copy(missedCallColorArgb = argb))
                }
                showMissedPicker = false
            }
        )
    }
}

@Composable
fun IncomingCallCategoryContent(
    config: PersonalizationConfig,
    onShowMessage: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PersonalizationLiveThemePreviewCard(
            config = config,
            initialMode = PreviewMode.INCOMING,
            showCustomizeButton = false
        )

        LiquidGlassCard(config = config) {
            LiquidGlassOptionSelector(
                title = "Incoming Screen Layout",
                options = IncomingCallLayoutStyle.entries,
                selected = config.incomingCall.layoutStyle,
                labelOf = { it.label },
                config = config,
                onSelect = { style ->
                    PersonalizationManager.updateDraft {
                        it.copy(incomingCall = it.incomingCall.copy(layoutStyle = style))
                    }
                },
                testTagPrefix = "incoming_layout"
            )
            Spacer(modifier = Modifier.height(12.dp))
            LiquidGlassOptionSelector(
                title = "Answer & Decline Shape",
                options = ButtonShapeStyle.entries,
                selected = config.incomingCall.buttonShape,
                labelOf = { it.label },
                config = config,
                onSelect = { shape ->
                    PersonalizationManager.updateDraft {
                        it.copy(incomingCall = it.incomingCall.copy(buttonShape = shape))
                    }
                },
                testTagPrefix = "incoming_btn_shape"
            )
            Spacer(modifier = Modifier.height(12.dp))
            LiquidGlassOptionSelector(
                title = "Control Button Size",
                options = ButtonSizeScale.entries,
                selected = config.incomingCall.buttonSize,
                labelOf = { it.label },
                config = config,
                onSelect = { size ->
                    PersonalizationManager.updateDraft {
                        it.copy(incomingCall = it.incomingCall.copy(buttonSize = size))
                    }
                },
                testTagPrefix = "incoming_btn_size"
            )
            Spacer(modifier = Modifier.height(10.dp))
            LiquidGlassToggleRow(
                title = "Caller Avatar Wave Glow",
                subtitle = "Animate concentric rings around incoming caller avatar",
                checked = config.incomingCall.showPulseGlow,
                onCheckedChange = { enabled ->
                    PersonalizationManager.updateDraft {
                        it.copy(incomingCall = it.incomingCall.copy(showPulseGlow = enabled))
                    }
                },
                config = config,
                testTag = "toggle_incoming_pulse"
            )
            LiquidGlassToggleRow(
                title = "Show Quick SMS Reply Pill",
                subtitle = "Display one-tap reject with SMS action while ringing",
                checked = config.incomingCall.showSmsReplyPill,
                onCheckedChange = { enabled ->
                    PersonalizationManager.updateDraft {
                        it.copy(incomingCall = it.incomingCall.copy(showSmsReplyPill = enabled))
                    }
                },
                config = config,
                testTag = "toggle_incoming_sms_pill"
            )
        }

        CallScreenWallpaperSyncCard(config = config, onShowMessage = onShowMessage)
    }
}

@Composable
fun OutgoingCallCategoryContent(
    config: PersonalizationConfig,
    onShowMessage: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PersonalizationLiveThemePreviewCard(
            config = config,
            initialMode = PreviewMode.OUTGOING,
            showCustomizeButton = false
        )

        LiquidGlassCard(config = config) {
            LiquidGlassOptionSelector(
                title = "Outgoing Screen Style",
                options = OutgoingCallLayoutStyle.entries,
                selected = config.outgoingCall.layoutStyle,
                labelOf = { it.label },
                config = config,
                onSelect = { style ->
                    PersonalizationManager.updateDraft {
                        it.copy(outgoingCall = it.outgoingCall.copy(layoutStyle = style))
                    }
                },
                testTagPrefix = "outgoing_layout"
            )
            Spacer(modifier = Modifier.height(12.dp))
            LiquidGlassSliderRow(
                title = "Calling Wave Glow Intensity",
                valueLabel = "${(config.outgoingCall.waveIntensity * 100).roundToInt()}%",
                value = config.outgoingCall.waveIntensity,
                valueRange = 0f..1f,
                onValueChange = { v ->
                    PersonalizationManager.updateDraft {
                        it.copy(outgoingCall = it.outgoingCall.copy(waveIntensity = v))
                    }
                },
                config = config,
                sliderTestTag = "outgoing_wave_slider"
            )
            LiquidGlassToggleRow(
                title = "Liquid Glass Caller Header Card",
                subtitle = "Frame caller info and SIM status inside a frosted glass panel",
                checked = config.outgoingCall.useGlassHeaderCard,
                onCheckedChange = { enabled ->
                    PersonalizationManager.updateDraft {
                        it.copy(outgoingCall = it.outgoingCall.copy(useGlassHeaderCard = enabled))
                    }
                },
                config = config,
                testTag = "toggle_outgoing_glass_header"
            )
        }

        CallScreenWallpaperSyncCard(config = config, onShowMessage = onShowMessage)
    }
}

@Composable
fun CallScreenWallpaperSyncCard(
    config: PersonalizationConfig,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val wallpaperConfig by CallScreenWallpaperManager.appliedConfig.collectAsState()

    val photoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val currentCfg = wallpaperConfig
            coroutineScope.launch {
                CallScreenWallpaperManager.importAndPersistPhotoUriAsync(context, uri)
                    .onSuccess { persisted ->
                        CallScreenWallpaperManager.applyWallpaperToAllCallsAsync(
                            context,
                            currentCfg.copy(
                                type = CallWallpaperType.PHOTO,
                                mediaUri = persisted
                            )
                        )
                        onShowMessage("Call wallpaper photo applied to all calls")
                    }
                    .onFailure { err ->
                        onShowMessage(err.localizedMessage ?: "Failed to load call wallpaper")
                    }
            }
        }
    }

    LiquidGlassCard(config = config) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Call Screen Wallpaper",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = wallpaperConfig.summarySubtitle(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "Reset call wallpaper",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(28.dp)
                    .clickable {
                        coroutineScope.launch {
                            CallScreenWallpaperManager.resetToDefaultAsync(context)
                            onShowMessage("Call screen wallpaper reset to System Default")
                        }
                    }
                    .padding(4.dp)
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CallScreenWallpaperManager.BUILT_IN_WALLPAPERS.forEach { preset ->
                val selected = wallpaperConfig.type == CallWallpaperType.BUILT_IN &&
                    wallpaperConfig.builtInId == preset.id
                Box(
                    modifier = Modifier
                        .width(96.dp)
                        .height(54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.verticalGradient(preset.gradientStops))
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.3f),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable {
                            val nextCfg = wallpaperConfig.copy(
                                type = CallWallpaperType.BUILT_IN,
                                builtInId = preset.id
                            )
                            coroutineScope.launch {
                                CallScreenWallpaperManager.applyWallpaperToAllCallsAsync(context, nextCfg)
                                onShowMessage("Applied ${preset.title} to call screens")
                            }
                        }
                        .padding(6.dp),
                    contentAlignment = Alignment.BottomStart
                ) {
                    Text(
                        text = preset.title,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        LiquidGlassSliderRow(
            title = "Call Wallpaper Blur",
            valueLabel = "${wallpaperConfig.blurRadiusDp.roundToInt()} dp",
            value = wallpaperConfig.blurRadiusDp,
            valueRange = CallScreenWallpaperManager.MIN_BLUR_DP..CallScreenWallpaperManager.MAX_BLUR_DP,
            onValueChange = { blur ->
                val nextCfg = wallpaperConfig.copy(blurRadiusDp = blur)
                coroutineScope.launch {
                    CallScreenWallpaperManager.applyWallpaperToAllCallsAsync(context, nextCfg)
                }
            },
            config = config
        )
        LiquidGlassSliderRow(
            title = "Call Wallpaper Darken",
            valueLabel = "${(wallpaperConfig.darkenAlpha * 100).roundToInt()}%",
            value = wallpaperConfig.darkenAlpha,
            valueRange = CallScreenWallpaperManager.MIN_DARKEN_ALPHA..CallScreenWallpaperManager.MAX_DARKEN_ALPHA,
            onValueChange = { alpha ->
                val nextCfg = wallpaperConfig.copy(darkenAlpha = alpha)
                coroutineScope.launch {
                    CallScreenWallpaperManager.applyWallpaperToAllCallsAsync(context, nextCfg)
                }
            },
            config = config
        )
        Spacer(modifier = Modifier.height(6.dp))
        LiquidGlassActionChip(
            label = "Choose Photo for Call Screens",
            icon = Icons.Default.Image,
            config = config,
            onClick = {
                photoLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}
