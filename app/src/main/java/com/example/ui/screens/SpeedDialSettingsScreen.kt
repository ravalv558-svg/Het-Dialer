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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ContactItem
import com.example.model.SpeedDialEntry
import com.example.ui.components.ContactCircleAvatar
import com.example.ui.theme.ColorOsGreen
import com.example.ui.theme.ColorOsRed
import com.example.ui.theme.ColorOsWhite

/**
 * Full-featured Speed Dial Settings Screen supporting digits 1 through 9.
 * Allows users to assign contacts (including selecting among multiple phone numbers)
 * or enter a custom phone number for any key 1–9, preview assigned entries, and clear slots.
 */
@Composable
fun SpeedDialSettingsScreen(
    speedDialEntries: Map<Int, SpeedDialEntry>,
    contacts: List<ContactItem>,
    initialSelectedDigit: Int? = null,
    onBack: () -> Unit,
    onAssignSpeedDial: (digit: Int, phoneNumber: String, contactName: String, contactId: Long?, photoUri: String?) -> Unit,
    onClearSpeedDial: (digit: Int) -> Unit,
    onQuickCall: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var editingDigit by remember(initialSelectedDigit) {
        mutableStateOf(initialSelectedDigit?.takeIf { it in 1..9 })
    }

    BackHandler {
        if (editingDigit != null) {
            editingDigit = null
        } else {
            onBack()
        }
    }

    val pageBg = MaterialTheme.colorScheme.surfaceVariant
    val cardBg = MaterialTheme.colorScheme.surface
    val textPrimary = MaterialTheme.colorScheme.onSurface
    val textSecondary = MaterialTheme.colorScheme.onSurfaceVariant
    val dividerColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    val assignedCount = speedDialEntries.keys.count { it in 1..9 }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(pageBg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .testTag("speed_dial_settings_screen")
    ) {
        // Top App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("speed_dial_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = textPrimary
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Speed dial",
                    color = textPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Keys 1–9 instant calling",
                    color = textSecondary,
                    fontSize = 12.sp
                )
            }
            Surface(
                color = ColorOsGreen.copy(alpha = 0.15f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .padding(end = 12.dp)
                    .testTag("speed_dial_assigned_count_badge")
            ) {
                Text(
                    text = "$assignedCount / 9",
                    color = ColorOsGreen,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .widthIn(max = 640.dp)
                .align(Alignment.CenterHorizontally)
                .testTag("speed_dial_slots_list"),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Instructional Banner
            item(key = "speed_dial_tip_banner") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Transparent,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        ColorOsGreen.copy(alpha = 0.16f),
                                        Color(0xFF0A84FF).copy(alpha = 0.12f)
                                    )
                                )
                            )
                            .border(
                                width = 1.dp,
                                color = ColorOsGreen.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(20.dp)
                            )
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(ColorOsGreen.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Speed,
                                contentDescription = null,
                                tint = ColorOsGreen,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Press & hold keys 1–9 on the dialer",
                                color = textPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Assign favorite contacts to any digit from 1 to 9 to place a call immediately with a long press.",
                                color = textSecondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }

            // Slots 1 through 9
            items(
                items = (1..9).toList(),
                key = { digit -> "speed_dial_slot_$digit" }
            ) { digit ->
                val entry = speedDialEntries[digit]
                SpeedDialSlotCard(
                    digit = digit,
                    entry = entry,
                    cardBg = cardBg,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    dividerColor = dividerColor,
                    onClickAssign = { editingDigit = digit },
                    onClickClear = { onClearSpeedDial(digit) },
                    onQuickCall = if (entry != null && onQuickCall != null) {
                        { onQuickCall(entry.phoneNumber) }
                    } else {
                        null
                    }
                )
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    // Contact Picker + Manual Entry Dialog for the selected digit (1..9)
    editingDigit?.let { digit ->
        SpeedDialAssignDialog(
            digit = digit,
            existingEntry = speedDialEntries[digit],
            contacts = contacts,
            cardBg = cardBg,
            pageBg = pageBg,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            dividerColor = dividerColor,
            onDismiss = { editingDigit = null },
            onAssign = { phone, name, contactId, photoUri ->
                onAssignSpeedDial(digit, phone, name, contactId, photoUri)
                editingDigit = null
            },
            onClear = {
                onClearSpeedDial(digit)
                editingDigit = null
            }
        )
    }
}

@Composable
private fun SpeedDialSlotCard(
    digit: Int,
    entry: SpeedDialEntry?,
    cardBg: Color,
    textPrimary: Color,
    textSecondary: Color,
    dividerColor: Color,
    onClickAssign: () -> Unit,
    onClickClear: () -> Unit,
    onQuickCall: (() -> Unit)?
) {
    val isAssigned = entry != null
    Surface(
        color = cardBg,
        shape = RoundedCornerShape(18.dp),
        tonalElevation = if (isAssigned) 1.dp else 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClickAssign)
            .testTag("speed_dial_slot_$digit")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Digit Key Badge (1..9)
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (isAssigned) ColorOsGreen else dividerColor.copy(alpha = 0.28f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = digit.toString(),
                    color = if (isAssigned) ColorOsWhite else textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            if (entry != null) {
                ContactCircleAvatar(
                    name = entry.displayLabel,
                    photoUri = entry.photoUri,
                    size = 40.dp,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.displayLabel,
                        color = textPrimary,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("speed_dial_slot_name_$digit")
                    )
                    if (entry.contactName.isNotBlank()) {
                        Text(
                            text = entry.phoneNumber,
                            color = textSecondary,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Text(
                            text = "Custom number · Key $digit",
                            color = textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
                if (onQuickCall != null) {
                    IconButton(
                        onClick = onQuickCall,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("speed_dial_call_$digit")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Call,
                            contentDescription = "Call ${entry.displayLabel}",
                            tint = ColorOsGreen,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onClickAssign,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("speed_dial_edit_$digit")
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Change speed dial key $digit",
                        tint = textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onClickClear,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("speed_dial_clear_$digit")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Remove speed dial key $digit",
                        tint = ColorOsRed,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Key $digit · Not assigned",
                        color = textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Tap to assign a contact or number",
                        color = textSecondary,
                        fontSize = 12.5.sp
                    )
                }
                Surface(
                    color = ColorOsGreen.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = ColorOsGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Assign",
                            color = ColorOsGreen,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedDialAssignDialog(
    digit: Int,
    existingEntry: SpeedDialEntry?,
    contacts: List<ContactItem>,
    cardBg: Color,
    pageBg: Color,
    textPrimary: Color,
    textSecondary: Color,
    dividerColor: Color,
    onDismiss: () -> Unit,
    onAssign: (phoneNumber: String, contactName: String, contactId: Long?, photoUri: String?) -> Unit,
    onClear: () -> Unit
) {
    val callableContacts = remember(contacts) {
        contacts.filter { contact -> contact.phones.any { it.number.isNotBlank() } }
    }
    var useManualEntry by remember(callableContacts) {
        mutableStateOf(callableContacts.isEmpty())
    }
    var searchQuery by remember { mutableStateOf("") }
    var manualNumber by remember(existingEntry) {
        mutableStateOf(existingEntry?.phoneNumber.orEmpty())
    }
    var manualLabel by remember(existingEntry) {
        mutableStateOf(existingEntry?.contactName.orEmpty())
    }
    var multiPhoneContact by remember { mutableStateOf<ContactItem?>(null) }

    val filteredContacts = remember(callableContacts, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            callableContacts
        } else {
            callableContacts.filter { contact ->
                contact.displayName.contains(q, ignoreCase = true) ||
                    contact.phones.any { it.number.contains(q, ignoreCase = true) }
            }
        }
    }

    // Secondary picker if a chosen contact has multiple phone numbers
    val contactToChooseNumber = multiPhoneContact
    if (contactToChooseNumber != null) {
        AlertDialog(
            onDismissRequest = { multiPhoneContact = null },
            containerColor = cardBg,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    text = "Select number for ${contactToChooseNumber.displayName}",
                    color = textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    contactToChooseNumber.phones.filter { it.number.isNotBlank() }.forEach { phone ->
                        Surface(
                            color = pageBg,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    multiPhoneContact = null
                                    onAssign(
                                        phone.number,
                                        contactToChooseNumber.displayName,
                                        contactToChooseNumber.id,
                                        contactToChooseNumber.photoUri
                                    )
                                }
                                .testTag("speed_dial_phone_option_${phone.number}")
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                                Text(
                                    text = phone.number,
                                    color = textPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = phone.typeLabel.ifBlank { "Mobile" },
                                    color = textSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { multiPhoneContact = null }) {
                    Text("Back", color = ColorOsGreen)
                }
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cardBg,
        shape = RoundedCornerShape(22.dp),
        title = {
            Column {
                Text(
                    text = "Assign Speed Dial Key $digit",
                    color = textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Choose a contact or enter a custom phone number",
                    color = textSecondary,
                    fontSize = 12.5.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Mode switcher pills: Contacts vs Manual Number
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(pageBg)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val contactsSelected = !useManualEntry
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (contactsSelected) cardBg else Color.Transparent)
                            .clickable { useManualEntry = false }
                            .padding(vertical = 8.dp)
                            .testTag("speed_dial_mode_contacts"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.PersonAdd,
                                contentDescription = null,
                                tint = if (contactsSelected) ColorOsGreen else textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Contacts",
                                color = if (contactsSelected) textPrimary else textSecondary,
                                fontSize = 13.sp,
                                fontWeight = if (contactsSelected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (useManualEntry) cardBg else Color.Transparent)
                            .clickable { useManualEntry = true }
                            .padding(vertical = 8.dp)
                            .testTag("speed_dial_mode_manual"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Dialpad,
                                contentDescription = null,
                                tint = if (useManualEntry) ColorOsGreen else textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Number",
                                color = if (useManualEntry) textPrimary else textSecondary,
                                fontSize = 13.sp,
                                fontWeight = if (useManualEntry) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }

                if (!useManualEntry) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search contacts") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = textSecondary
                            )
                        },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Clear search",
                                        tint = textSecondary
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("speed_dial_contact_search_input")
                    )

                    if (filteredContacts.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (callableContacts.isEmpty()) {
                                    "No saved contacts found"
                                } else {
                                    "No contacts match \"$searchQuery\""
                                },
                                color = textSecondary,
                                fontSize = 13.5.sp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            TextButton(onClick = { useManualEntry = true }) {
                                Text("Enter number manually", color = ColorOsGreen)
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            items(
                                items = filteredContacts,
                                key = { it.id }
                            ) { contact ->
                                val validPhones = contact.phones.filter { it.number.isNotBlank() }
                                val primaryNum = contact.primaryPhone ?: validPhones.firstOrNull()?.number.orEmpty()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            if (validPhones.size > 1) {
                                                multiPhoneContact = contact
                                            } else if (primaryNum.isNotBlank()) {
                                                onAssign(
                                                    primaryNum,
                                                    contact.displayName,
                                                    contact.id,
                                                    contact.photoUri
                                                )
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 10.dp)
                                        .testTag("speed_dial_contact_item_${contact.id}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ContactCircleAvatar(
                                        name = contact.displayName,
                                        photoUri = contact.photoUri,
                                        size = 38.dp,
                                        fontSize = 14.sp
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = contact.displayName,
                                            color = textPrimary,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (validPhones.size > 1) {
                                                "$primaryNum · +${validPhones.size - 1} more"
                                            } else {
                                                primaryNum
                                            },
                                            color = textSecondary,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                HorizontalDivider(
                                    color = dividerColor.copy(alpha = 0.4f),
                                    thickness = 0.5.dp
                                )
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = manualLabel,
                        onValueChange = { manualLabel = it },
                        label = { Text("Label / Contact name (optional)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("speed_dial_manual_label_input")
                    )
                    OutlinedTextField(
                        value = manualNumber,
                        onValueChange = { manualNumber = it },
                        label = { Text("Phone number for key $digit") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("speed_dial_manual_number_input")
                    )
                }
            }
        },
        confirmButton = {
            if (useManualEntry) {
                Button(
                    onClick = {
                        val trimmed = manualNumber.trim()
                        if (trimmed.isNotEmpty()) {
                            onAssign(trimmed, manualLabel.trim(), null, null)
                        }
                    },
                    enabled = manualNumber.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = ColorOsGreen),
                    modifier = Modifier.testTag("speed_dial_manual_save_button")
                ) {
                    Text("Save", color = ColorOsWhite)
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (existingEntry != null) {
                    TextButton(
                        onClick = onClear,
                        modifier = Modifier.testTag("speed_dial_dialog_clear_button")
                    ) {
                        Text("Remove", color = ColorOsRed)
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("speed_dial_dialog_cancel_button")
                ) {
                    Text("Cancel", color = textSecondary)
                }
            }
        }
    )
}
