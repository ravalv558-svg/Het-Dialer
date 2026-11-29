package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MicNone
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ContactItem
import com.example.telecom.CallRecordingManager
import com.example.telecom.CallRecordingSessionState
import com.example.telecom.SavedCallRecording
import com.example.ui.theme.ColorOsIncomingGreen
import com.example.ui.theme.ColorOsRed
import com.example.ui.theme.ColorOsWhite

/**
 * Header row for the Contact Details "Call Recordings" section, matching the "Call logs" header.
 * Displays the "View all" action only when more than [CallRecordingManager.CONTACT_RECORDINGS_PREVIEW_LIMIT]
 * recordings exist for the selected contact.
 */
@Composable
internal fun ContactCallRecordingsSectionHeader(
    totalCount: Int,
    onViewAllClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 620.dp)
            .padding(start = 28.dp, end = 28.dp, top = 18.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Call Recordings",
            color = HetIceBlue.copy(alpha = 0.85f),
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.3.sp,
            modifier = Modifier.testTag("contact_detail_recordings_header")
        )
        if (totalCount > CallRecordingManager.CONTACT_RECORDINGS_PREVIEW_LIMIT) {
            Text(
                text = "View all",
                color = ColorOsIncomingGreen,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onViewAllClick() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("contact_detail_view_all_recordings")
            )
        }
    }
}

/**
 * Preview glass card placed directly below "Call logs" in Contact Details.
 * Displays up to the latest 5 recordings (newest first) for this contact only, or a clean empty state.
 */
@Composable
internal fun ContactCallRecordingsPreviewCard(
    recordings: List<SavedCallRecording>,
    recordingSession: CallRecordingSessionState,
    unavailableRecordingIds: Set<String>,
    cardRadius: Dp,
    textPrimary: Color,
    textMuted: Color,
    dividerColor: Color,
    onTogglePlay: (SavedCallRecording) -> Unit,
    onRequestDelete: (SavedCallRecording) -> Unit,
    modifier: Modifier = Modifier
) {
    val previewRecordings = remember(recordings) {
        recordings.take(CallRecordingManager.CONTACT_RECORDINGS_PREVIEW_LIMIT)
    }

    SmartProfileGlassCard(
        cornerRadius = cardRadius,
        contentPadding = PaddingValues(vertical = 8.dp),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 620.dp)
            .padding(horizontal = 18.dp)
            .testTag("contact_detail_recordings_card")
    ) {
        if (previewRecordings.isEmpty()) {
            ContactCallRecordingsEmptyState(
                textPrimary = textPrimary,
                textMuted = textMuted,
                testTag = "contact_detail_recordings_empty"
            )
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                previewRecordings.forEachIndexed { idx, recording ->
                    ContactCallRecordingRow(
                        recording = recording,
                        recordingSession = recordingSession,
                        isFileUnavailable = unavailableRecordingIds.contains(recording.id),
                        textPrimary = textPrimary,
                        textMuted = textMuted,
                        onTogglePlay = { onTogglePlay(recording) },
                        onRequestDelete = { onRequestDelete(recording) }
                    )
                    if (idx < previewRecordings.lastIndex) {
                        HorizontalDivider(
                            color = dividerColor,
                            thickness = 0.75.dp,
                            modifier = Modifier.padding(start = 66.dp, end = 18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ContactCallRecordingsEmptyState(
    textPrimary: Color,
    textMuted: Color,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(HetSteelBlue.copy(alpha = 0.22f))
                .border(1.dp, HetIceBlue.copy(alpha = 0.24f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.MicNone,
                contentDescription = null,
                tint = HetIceBlue.copy(alpha = 0.85f),
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "No call recordings for this contact",
            color = textPrimary.copy(alpha = 0.92f),
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Recordings from calls with this contact will appear here.",
            color = textMuted,
            fontSize = 12.5.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun ContactCallRecordingRow(
    recording: SavedCallRecording,
    recordingSession: CallRecordingSessionState,
    isFileUnavailable: Boolean,
    textPrimary: Color,
    textMuted: Color,
    onTogglePlay: () -> Unit,
    onRequestDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isThisPlaying = recordingSession.playingRecordingId == recording.id && recordingSession.isPlaybackPlaying
    val isThisPaused = recordingSession.playingRecordingId == recording.id && recordingSession.isPlaybackPaused
    val formattedDateTime = remember(recording.timestampMillis) {
        CallRecordingManager.formatTimestamp(recording.timestampMillis)
    }
    val formattedDuration = remember(recording.durationSeconds) {
        CallRecordingManager.formatDurationShort(recording.durationSeconds)
    }

    val playbackSubtitle = when {
        isFileUnavailable -> "File unavailable · $formattedDuration"
        isThisPlaying || isThisPaused -> {
            val posSec = (recordingSession.playbackPositionMs / 1000L).coerceAtLeast(0L)
            val totalSec = if (recordingSession.playbackDurationMs > 0) {
                (recordingSession.playbackDurationMs / 1000L).coerceAtLeast(1L)
            } else {
                recording.durationSeconds
            }
            val stateLabel = if (isThisPlaying) "Playing" else "Paused"
            "$stateLabel · ${CallRecordingManager.formatDurationShort(posSec)} / ${CallRecordingManager.formatDurationShort(totalSec)}"
        }
        else -> {
            val dir = recording.callDirection.takeIf { it.isNotBlank() }
            if (dir != null) "$formattedDuration · $dir" else formattedDuration
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
            .testTag("contact_recording_row_${recording.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onTogglePlay,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("contact_recording_play_${recording.id}")
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isFileUnavailable -> ColorOsRed.copy(alpha = 0.18f)
                            isThisPlaying -> ColorOsIncomingGreen.copy(alpha = 0.28f)
                            else -> HetSteelBlue.copy(alpha = 0.28f)
                        }
                    )
                    .border(
                        width = 1.dp,
                        color = when {
                            isFileUnavailable -> ColorOsRed.copy(alpha = 0.45f)
                            isThisPlaying -> ColorOsIncomingGreen.copy(alpha = 0.65f)
                            else -> HetIceBlue.copy(alpha = 0.30f)
                        },
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when {
                        isFileUnavailable -> Icons.Filled.ErrorOutline
                        isThisPlaying -> Icons.Filled.Pause
                        else -> Icons.Filled.PlayArrow
                    },
                    contentDescription = when {
                        isFileUnavailable -> "Recording file unavailable"
                        isThisPlaying -> "Pause recording"
                        else -> "Play recording"
                    },
                    tint = when {
                        isFileUnavailable -> Color(0xFFFFB4AB)
                        isThisPlaying -> ColorOsIncomingGreen
                        else -> HetIceBlue
                    },
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formattedDateTime,
                    color = textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isThisPlaying) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Filled.GraphicEq,
                        contentDescription = "Playing",
                        tint = ColorOsIncomingGreen,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = playbackSubtitle,
                color = when {
                    isFileUnavailable -> Color(0xFFFFB4AB)
                    isThisPlaying -> ColorOsIncomingGreen
                    else -> textMuted
                },
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(
            onClick = onRequestDelete,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("contact_recording_delete_${recording.id}")
        ) {
            Icon(
                imageVector = Icons.Filled.DeleteOutline,
                contentDescription = "Delete recording",
                tint = textMuted.copy(alpha = 0.90f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Dedicated full-screen list showing all call recordings associated with the selected contact,
 * sorted newest first, with a clear return path back to Contact Details.
 */
@Composable
internal fun ContactAllRecordingsScreen(
    contact: ContactItem,
    recordings: List<SavedCallRecording>,
    recordingSession: CallRecordingSessionState,
    unavailableRecordingIds: Set<String>,
    customPhotoUri: String,
    reducedMotion: Boolean,
    cardRadius: Dp,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onTogglePlay: (SavedCallRecording) -> Unit,
    onRequestDelete: (SavedCallRecording) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val textPrimary = ColorOsWhite
    val textMuted = HetSkyBlue.copy(alpha = 0.88f)
    val dividerColor = HetSkyBlue.copy(alpha = 0.22f)
    val countLabel = if (recordings.size == 1) "1 recording" else "${recordings.size} recordings"

    SmartProfile3DBackdrop(
        customPhotoUri = customPhotoUri,
        reducedMotion = reducedMotion,
        modifier = modifier.fillMaxSize()
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 620.dp)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassTopActionButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to Contact Details",
                        tint = HetIceBlue,
                        onClick = onBack,
                        testTag = "contact_all_recordings_back_btn"
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Call Recordings",
                            color = textPrimary,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${contact.displayName} · $countLabel",
                            color = HetIceBlue.copy(alpha = 0.80f),
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("contact_all_recordings_subtitle")
                        )
                    }
                }

                if (recordings.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 620.dp)
                            .padding(horizontal = 18.dp, vertical = 16.dp)
                    ) {
                        SmartProfileGlassCard(
                            cornerRadius = cardRadius,
                            contentPadding = PaddingValues(vertical = 12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ContactCallRecordingsEmptyState(
                                textPrimary = textPrimary,
                                textMuted = textMuted,
                                testTag = "contact_all_recordings_empty"
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 620.dp)
                            .testTag("contact_all_recordings_list"),
                        contentPadding = PaddingValues(
                            start = 18.dp,
                            end = 18.dp,
                            top = 8.dp,
                            bottom = 32.dp
                        )
                    ) {
                        itemsIndexed(
                            items = recordings,
                            key = { _, rec -> rec.id }
                        ) { index, recording ->
                            val isFirst = index == 0
                            val isLast = index == recordings.lastIndex
                            val shape = RoundedCornerShape(
                                topStart = if (isFirst) cardRadius else 0.dp,
                                topEnd = if (isFirst) cardRadius else 0.dp,
                                bottomStart = if (isLast) cardRadius else 0.dp,
                                bottomEnd = if (isLast) cardRadius else 0.dp
                            )
                            Surface(
                                color = HetOceanBlue.copy(alpha = 0.62f),
                                shape = shape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = 0.75.dp,
                                        color = HetIceBlue.copy(alpha = 0.14f),
                                        shape = shape
                                    )
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    ContactCallRecordingRow(
                                        recording = recording,
                                        recordingSession = recordingSession,
                                        isFileUnavailable = unavailableRecordingIds.contains(recording.id),
                                        textPrimary = textPrimary,
                                        textMuted = textMuted,
                                        onTogglePlay = { onTogglePlay(recording) },
                                        onRequestDelete = { onRequestDelete(recording) }
                                    )
                                    if (!isLast) {
                                        HorizontalDivider(
                                            color = dividerColor,
                                            thickness = 0.75.dp,
                                            modifier = Modifier.padding(start = 66.dp, end = 18.dp)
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
}

@Composable
internal fun DeleteContactRecordingConfirmDialog(
    recording: SavedCallRecording,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("contact_recording_delete_dialog"),
        containerColor = HetOceanBlue,
        titleContentColor = ColorOsWhite,
        textContentColor = HetIceBlue.copy(alpha = 0.88f),
        title = {
            Text(
                text = "Delete call recording?",
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Text(
                text = "This permanently removes the local recording from ${CallRecordingManager.formatTimestamp(recording.timestampMillis)} (${CallRecordingManager.formatDurationShort(recording.durationSeconds)})."
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirmDelete,
                modifier = Modifier.testTag("contact_recording_delete_confirm_btn")
            ) {
                Text(text = "Delete", color = ColorOsRed, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("contact_recording_delete_cancel_btn")
            ) {
                Text(text = "Cancel", color = HetIceBlue)
            }
        }
    )
}
