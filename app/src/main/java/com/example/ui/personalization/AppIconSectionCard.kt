package com.example.ui.personalization

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.data.AppIconManager
import com.example.data.AppIconOption
import com.example.data.AppIconSwitchResult
import com.example.model.PersonalizationConfig
import com.example.ui.theme.ColorOsGreen
import kotlinx.coroutines.launch

/**
 * Embedded "App Icon" section inside HET Personalization Studio.
 * Displays all 8 adaptive launcher icons in a responsive grid, highlights the currently
 * active launcher icon, supports Apply and Reset to Default, and displays confirmation status.
 */
@Composable
fun AppIconSectionCard(
    config: PersonalizationConfig,
    columns: Int = 2,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    isDebugBuild: Boolean = BuildConfig.DEBUG
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val iconState by AppIconManager.state.collectAsStateWithLifecycle()
    var isApplyingIcon by remember { mutableStateOf(false) }

    LaunchedEffect(context, isDebugBuild) {
        AppIconManager.ensureInitializedAndRecoverAsync(context, isDebugBuild = isDebugBuild)
    }

    var selectedPreviewIcon by remember(iconState.activeIcon) {
        mutableStateOf(iconState.activeIcon)
    }

    val isDark = isPersonalizationDark(config)
    val accent = if (config.useCustomColors) config.primaryColor else Color(0xFF0A84FF)
    val gridColumns = if (columns >= 4) 4 else 2

    LiquidGlassCard(
        config = config,
        cornerRadius = 24.dp,
        highlightAccent = accent,
        contentPadding = 16.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("app_icon_section_card")
    ) {
        // Section Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "App Icon",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .semantics { heading() }
                        .testTag("app_icon_section_title")
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Customize the HET Dialer launcher icon on your home screen",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = if (isDark) 0.24f else 0.12f))
                    .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 9.dp, vertical = 4.dp)
                    .testTag("app_icon_all_free_badge")
            ) {
                Text(
                    text = "All Free",
                    color = if (isDark) Color(0xFF93D5FF) else accent,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Active / Selected Icon Live Preview Stage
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
                .testTag("app_icon_preview_stage"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconAdaptivePreview(
                icon = selectedPreviewIcon,
                size = 64.dp,
                cornerRadius = 17.dp
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                val isShowingActive = selectedPreviewIcon == iconState.activeIcon
                Text(
                    text = if (isShowingActive) "CURRENTLY ACTIVE ICON" else "SELECTED PREVIEW",
                    color = if (isShowingActive) ColorOsGreen else accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.testTag("app_icon_preview_badge")
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = selectedPreviewIcon.displayName,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("app_icon_selected_name")
                )
                Text(
                    text = selectedPreviewIcon.subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "Active on launcher: ${iconState.activeIcon.displayName}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("app_icon_active_summary")
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Responsive Grid of all 8 Icons
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("app_icon_grid"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AppIconOption.entries.chunked(gridColumns).forEach { rowIcons ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowIcons.forEach { option ->
                        val isActive = option == iconState.activeIcon
                        val isSelected = option == selectedPreviewIcon
                        AppIconGridTile(
                            option = option,
                            isActive = isActive,
                            isSelected = isSelected,
                            isDark = isDark,
                            accent = accent,
                            onClick = { selectedPreviewIcon = option },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(gridColumns - rowIcons.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Apply & Reset to Default Action Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                enabled = !isApplyingIcon,
                onClick = {
                    if (isApplyingIcon) return@OutlinedButton
                    isApplyingIcon = true
                    selectedPreviewIcon = AppIconOption.DEFAULT
                    coroutineScope.launch {
                        try {
                            val result = AppIconManager.resetToDefaultAsync(
                                context = context,
                                isDebugBuild = iconState.isDeveloperAdFreeMode
                            )
                            val msg = when (result) {
                                is AppIconSwitchResult.Applied -> result.message
                                is AppIconSwitchResult.AlreadyActive -> result.message
                                is AppIconSwitchResult.RequiresUnlock -> result.message
                                is AppIconSwitchResult.Failed -> result.message
                            }
                            onShowMessage(msg)
                        } finally {
                            isApplyingIcon = false
                        }
                    }
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("app_icon_reset_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.RestartAlt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Reset to Default",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Button(
                enabled = !isApplyingIcon,
                onClick = {
                    if (isApplyingIcon) return@Button
                    isApplyingIcon = true
                    val chosenIcon = selectedPreviewIcon
                    coroutineScope.launch {
                        try {
                            val result = AppIconManager.applyIconAsync(
                                context = context,
                                targetIcon = chosenIcon,
                                isDebugBuild = iconState.isDeveloperAdFreeMode
                            )
                            val msg = when (result) {
                                is AppIconSwitchResult.Applied -> result.message
                                is AppIconSwitchResult.AlreadyActive -> result.message
                                is AppIconSwitchResult.RequiresUnlock -> result.message
                                is AppIconSwitchResult.Failed -> result.message
                            }
                            onShowMessage(msg)
                        } finally {
                            isApplyingIcon = false
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("app_icon_apply_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Apply",
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Inline Confirmation / Status Feedback Banner
        AnimatedVisibility(
            visible = !iconState.lastStatusMessage.isNullOrBlank(),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            iconState.lastStatusMessage?.let { statusMsg ->
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (isDark) ColorOsGreen.copy(alpha = 0.16f)
                            else ColorOsGreen.copy(alpha = 0.10f)
                        )
                        .border(
                            width = 1.dp,
                            color = ColorOsGreen.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .semantics(mergeDescendants = true) {}
                        .testTag("app_icon_status_message"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = ColorOsGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = statusMsg,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Adaptive icons supported on Android 8.0+ with fallback icons on Android 7.0+. Launchers may briefly refresh after applying.",
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            fontSize = 11.sp,
            lineHeight = 15.sp
        )
    }
}

@Composable
private fun AppIconGridTile(
    option: AppIconOption,
    isActive: Boolean,
    isSelected: Boolean,
    isDark: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tileBg = when {
        isSelected -> accent.copy(alpha = if (isDark) 0.24f else 0.12f)
        isDark -> Color.White.copy(alpha = 0.05f)
        else -> Color.White.copy(alpha = 0.72f)
    }
    val tileBorder = when {
        isSelected -> accent
        isActive -> ColorOsGreen.copy(alpha = 0.7f)
        else -> Color.White.copy(alpha = if (isDark) 0.14f else 0.72f)
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(tileBg)
            .border(
                width = if (isSelected || isActive) 1.7.dp else 1.dp,
                color = tileBorder,
                shape = RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp)
            .testTag("app_icon_option_${option.id}"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            AppIconAdaptivePreview(
                icon = option,
                size = 56.dp,
                cornerRadius = 15.dp
            )
            if (isActive) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(ColorOsGreen)
                        .border(1.5.dp, Color.White, CircleShape)
                        .testTag("app_icon_active_badge_${option.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Active icon",
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = option.displayName,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(2.dp))

        val statusCaption = when {
            isActive -> "Active"
            option.isDefault -> "Default · Free"
            else -> option.subtitle
        }
        Text(
            text = statusCaption,
            color = when {
                isActive -> ColorOsGreen
                isSelected -> accent
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            fontSize = 10.5.sp,
            fontWeight = if (isActive || isSelected) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Renders an accurate adaptive launcher icon preview by compositing the icon's
 * 108dp background + foreground vector drawables scaled to Android's 72dp visible viewport
 * inside a rounded squircle mask.
 */
@Composable
fun AppIconAdaptivePreview(
    icon: AppIconOption,
    size: Dp,
    cornerRadius: Dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .border(
                width = 0.8.dp,
                color = if (icon == AppIconOption.MINIMAL_WHITE) {
                    Color(0xFFCBD5E1)
                } else {
                    Color.White.copy(alpha = 0.25f)
                },
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = icon.backgroundDrawableRes),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .scale(1.42f)
        )
        Image(
            painter = painterResource(id = icon.foregroundDrawableRes),
            contentDescription = "${icon.displayName} app icon preview",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .scale(1.42f)
        )
    }
}
