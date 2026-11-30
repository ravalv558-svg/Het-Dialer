package com.example.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.model.CallDirection
import com.example.model.CallLogItem
import com.example.ui.components.DialerEmptyStateCard
import com.example.ui.theme.ColorOsGreen
import com.example.ui.theme.ColorOsRed
import com.example.ui.theme.LocalPersonalizationConfig

private val InsightsOutgoingBlue = Color(0xFF0A84FF)

data class TopContactedPerson(
    val key: String,
    val displayName: String,
    val phoneNumber: String,
    val photoUri: String?,
    val contactId: Long?,
    val totalCalls: Int,
    val incomingCalls: Int,
    val outgoingCalls: Int,
    val missedCalls: Int,
    val totalDurationSeconds: Long,
    val latestCallLog: CallLogItem
)

data class CallHistoryInsightsSummary(
    val totalCalls: Int,
    val incomingCount: Int,
    val outgoingCount: Int,
    val missedCount: Int,
    val blockedCount: Int,
    val totalTalkDurationSeconds: Long,
    val topContacted: List<TopContactedPerson>
)

fun computeCallHistoryInsights(callLogs: List<CallLogItem>): CallHistoryInsightsSummary {
    if (callLogs.isEmpty()) {
        return CallHistoryInsightsSummary(
            totalCalls = 0,
            incomingCount = 0,
            outgoingCount = 0,
            missedCount = 0,
            blockedCount = 0,
            totalTalkDurationSeconds = 0L,
            topContacted = emptyList()
        )
    }

    var incoming = 0
    var outgoing = 0
    var missed = 0
    var blocked = 0
    var totalSeconds = 0L

    data class Accumulator(
        var displayName: String,
        val phoneNumber: String,
        var photoUri: String?,
        var contactId: Long?,
        var totalCalls: Int = 0,
        var incomingCalls: Int = 0,
        var outgoingCalls: Int = 0,
        var missedCalls: Int = 0,
        var durationSeconds: Long = 0L,
        val latestLog: CallLogItem
    )

    val byPerson = LinkedHashMap<String, Accumulator>()

    for (log in callLogs) {
        when (log.direction) {
            CallDirection.INCOMING -> incoming++
            CallDirection.OUTGOING -> outgoing++
            CallDirection.MISSED, CallDirection.REJECTED -> missed++
            CallDirection.BLOCKED -> blocked++
        }
        if (log.durationSeconds > 0L) {
            totalSeconds += log.durationSeconds
        }

        val digits = log.number.filter { it.isDigit() }
        val key = when {
            log.contactId != null && log.contactId > 0L -> "cid_${log.contactId}"
            digits.length >= 7 -> "num_${digits.takeLast(10)}"
            log.number.isNotBlank() -> "raw_${log.number.trim()}"
            else -> "unknown"
        }

        val acc = byPerson.getOrPut(key) {
            Accumulator(
                displayName = log.displayTitle,
                phoneNumber = log.formattedNumber.ifBlank { log.number },
                photoUri = log.photoUri,
                contactId = log.contactId,
                latestLog = log
            )
        }
        acc.totalCalls++
        when (log.direction) {
            CallDirection.INCOMING -> acc.incomingCalls++
            CallDirection.OUTGOING -> acc.outgoingCalls++
            CallDirection.MISSED, CallDirection.REJECTED -> acc.missedCalls++
            CallDirection.BLOCKED -> Unit
        }
        if (log.durationSeconds > 0L) {
            acc.durationSeconds += log.durationSeconds
        }
        if (!log.cachedName.isNullOrBlank() && acc.displayName == acc.phoneNumber) {
            acc.displayName = log.cachedName
        }
        if (acc.photoUri.isNullOrBlank() && !log.photoUri.isNullOrBlank()) {
            acc.photoUri = log.photoUri
        }
        if (acc.contactId == null && log.contactId != null) {
            acc.contactId = log.contactId
        }
    }

    val topPeople = byPerson.entries
        .filter { it.key != "unknown" }
        .map { (k, acc) ->
            TopContactedPerson(
                key = k,
                displayName = acc.displayName,
                phoneNumber = acc.phoneNumber,
                photoUri = acc.photoUri,
                contactId = acc.contactId,
                totalCalls = acc.totalCalls,
                incomingCalls = acc.incomingCalls,
                outgoingCalls = acc.outgoingCalls,
                missedCalls = acc.missedCalls,
                totalDurationSeconds = acc.durationSeconds,
                latestCallLog = acc.latestLog
            )
        }
        .sortedWith(
            compareByDescending<TopContactedPerson> { it.totalCalls }
                .thenByDescending { it.totalDurationSeconds }
        )
        .take(8)

    return CallHistoryInsightsSummary(
        totalCalls = callLogs.size,
        incomingCount = incoming,
        outgoingCount = outgoing,
        missedCount = missed,
        blockedCount = blocked,
        totalTalkDurationSeconds = totalSeconds,
        topContacted = topPeople
    )
}

@Composable
fun CallHistoryInsightsSection(
    callLogs: List<CallLogItem>,
    onCallNumber: (String) -> Unit,
    onOpenContactDetail: (CallLogItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val personalization = LocalPersonalizationConfig.current
    val colorScheme = MaterialTheme.colorScheme
    val accent = if (personalization.useCustomColors) personalization.primaryColor else ColorOsGreen
    val insights = remember(callLogs) { computeCallHistoryInsights(callLogs) }

    var animateBars by remember { mutableStateOf(false) }
    LaunchedEffect(insights.totalCalls) {
        animateBars = true
    }

    if (insights.totalCalls == 0) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            DialerEmptyStateCard(
                icon = Icons.Filled.BarChart,
                title = "No call insights yet",
                subtitle = "Once you make or receive calls, your call breakdown, talk time, and top contacted people will appear right here.",
                accentColor = accent,
                testTag = "insights_empty_state"
            )
        }
        return
    }

    val animatedTotal by animateIntAsState(
        targetValue = if (animateBars) insights.totalCalls else 0,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "insights_total_count"
    )
    val denom = insights.totalCalls.coerceAtLeast(1).toFloat()
    val incomingFraction by animateFloatAsState(
        targetValue = if (animateBars) (insights.incomingCount / denom).coerceIn(0f, 1f) else 0f,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "insights_incoming_frac"
    )
    val outgoingFraction by animateFloatAsState(
        targetValue = if (animateBars) (insights.outgoingCount / denom).coerceIn(0f, 1f) else 0f,
        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        label = "insights_outgoing_frac"
    )
    val missedFraction by animateFloatAsState(
        targetValue = if (animateBars) (insights.missedCount / denom).coerceIn(0f, 1f) else 0f,
        animationSpec = tween(durationMillis = 750, easing = FastOutSlowInEasing),
        label = "insights_missed_frac"
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("call_history_insights_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 124.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Summary Card
        item(key = "insights_hero_card") {
            Surface(
                color = colorScheme.surface,
                shape = RoundedCornerShape(24.dp),
                tonalElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = accent.copy(alpha = 0.24f),
                        shape = RoundedCornerShape(24.dp)
                    )
                    .testTag("insights_summary_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    accent.copy(alpha = 0.12f),
                                    colorScheme.surface
                                )
                            )
                        )
                        .padding(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "CALL ACTIVITY OVERVIEW",
                                color = accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.0.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = "$animatedTotal",
                                    color = colorScheme.onSurface,
                                    fontSize = 36.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.testTag("insights_total_calls_value")
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (insights.totalCalls == 1) "total call" else "total calls",
                                    color = colorScheme.onSurfaceVariant,
                                    fontSize = 15.sp,
                                    modifier = Modifier.padding(bottom = 6.dp)
                                )
                            }
                        }

                        Surface(
                            color = accent.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Schedule,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = formatInsightsTalkTime(insights.totalTalkDurationSeconds),
                                    color = colorScheme.onSurface,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Segmented Proportional Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(colorScheme.surfaceVariant),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (incomingFraction > 0.005f) {
                            Box(
                                modifier = Modifier
                                    .weight(incomingFraction)
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(ColorOsGreen)
                            )
                        }
                        if (outgoingFraction > 0.005f) {
                            Box(
                                modifier = Modifier
                                    .weight(outgoingFraction)
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(InsightsOutgoingBlue)
                            )
                        }
                        if (missedFraction > 0.005f) {
                            Box(
                                modifier = Modifier
                                    .weight(missedFraction)
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(ColorOsRed)
                            )
                        }
                        val remaining = (1f - incomingFraction - outgoingFraction - missedFraction).coerceAtLeast(0f)
                        if (remaining > 0.005f) {
                            Box(
                                modifier = Modifier
                                    .weight(remaining)
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // 3-Column Stat Breakdown
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        InsightDirectionMiniCard(
                            label = "Incoming",
                            count = insights.incomingCount,
                            color = ColorOsGreen,
                            icon = Icons.AutoMirrored.Filled.CallReceived,
                            testTag = "insights_incoming_stat",
                            modifier = Modifier.weight(1f)
                        )
                        InsightDirectionMiniCard(
                            label = "Outgoing",
                            count = insights.outgoingCount,
                            color = InsightsOutgoingBlue,
                            icon = Icons.AutoMirrored.Filled.CallMade,
                            testTag = "insights_outgoing_stat",
                            modifier = Modifier.weight(1f)
                        )
                        InsightDirectionMiniCard(
                            label = "Missed",
                            count = insights.missedCount,
                            color = ColorOsRed,
                            icon = Icons.AutoMirrored.Filled.CallMissed,
                            testTag = "insights_missed_stat",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (insights.blockedCount > 0) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Block,
                                contentDescription = null,
                                tint = ColorOsRed,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "${insights.blockedCount} blocked call${if (insights.blockedCount == 1) "" else "s"} filtered automatically",
                                color = colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        // Top Contacted Header
        if (insights.topContacted.isNotEmpty()) {
            item(key = "insights_top_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Top Contacted People",
                        color = colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Most frequent",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
            }

            val maxPersonCalls = insights.topContacted.first().totalCalls.coerceAtLeast(1)
            itemsIndexed(
                items = insights.topContacted,
                key = { _, person -> person.key }
            ) { index, person ->
                TopContactedPersonRow(
                    rank = index + 1,
                    person = person,
                    maxCalls = maxPersonCalls,
                    accent = accent,
                    onOpenDetail = { onOpenContactDetail(person.latestCallLog) },
                    onCallClick = { onCallNumber(person.latestCallLog.number) },
                    modifier = Modifier.animateItem()
                )
            }
        }
    }
}

@Composable
private fun InsightDirectionMiniCard(
    label: String,
    count: Int,
    color: Color,
    icon: ImageVector,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(color.copy(alpha = 0.10f))
            .border(1.dp, color.copy(alpha = 0.22f), RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.Start
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                color = colorScheme.onSurfaceVariant,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "$count",
            color = colorScheme.onSurface,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun TopContactedPersonRow(
    rank: Int,
    person: TopContactedPerson,
    maxCalls: Int,
    accent: Color,
    onOpenDetail: () -> Unit,
    onCallClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val barRatio = (person.totalCalls.toFloat() / maxCalls.toFloat()).coerceIn(0.12f, 1f)
    val initial = person.displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "#"

    Surface(
        color = colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpenDetail)
            .testTag("insights_top_person_$rank")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Rank badge
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(
                        if (rank <= 3) accent.copy(alpha = 0.16f)
                        else colorScheme.surfaceVariant
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$rank",
                    color = if (rank <= 3) accent else colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            // Avatar
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                if (!person.photoUri.isNullOrBlank()) {
                    AsyncImage(
                        model = person.photoUri,
                        contentDescription = person.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = initial,
                        color = accent,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = person.displayName,
                    color = colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                val durationStr = if (person.totalDurationSeconds > 0L) {
                    " · ${formatInsightsTalkTime(person.totalDurationSeconds)}"
                } else {
                    ""
                }
                Text(
                    text = "${person.totalCalls} call${if (person.totalCalls == 1) "" else "s"}$durationStr",
                    color = colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(colorScheme.surfaceVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(barRatio)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(accent, accent.copy(alpha = 0.65f))
                                )
                            )
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            IconButton(
                onClick = onCallClick,
                modifier = Modifier.testTag("insights_call_person_$rank")
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(ColorOsGreen.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Call,
                        contentDescription = "Call ${person.displayName}",
                        tint = ColorOsGreen,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

private fun formatInsightsTalkTime(totalSeconds: Long): String {
    if (totalSeconds <= 0L) return "0m talk"
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return when {
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m ${seconds}s"
        else -> "${seconds}s"
    }
}
