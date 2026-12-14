package com.example.viewmodel

import android.Manifest
import android.app.Application
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BackupRestoreManager
import com.example.data.DialerRepository
import com.example.data.PersonalizationManager
import com.example.model.AppThemeMode
import com.example.model.BlockedNumberEntry
import com.example.model.CallLogItem
import com.example.model.ContactFormData
import com.example.model.ContactItem
import com.example.model.ContactSortOrder
import com.example.model.DeletedContactEntry
import com.example.model.DuplicateContactGroup
import com.example.model.OutgoingSimPreference
import com.example.model.OutgoingSimPreferenceMode
import com.example.model.PersonalizationCategory
import com.example.model.PhoneNumberEntry
import com.example.model.PinnedFavoriteEntry
import com.example.model.RingtoneOption
import com.example.model.SimAccountInfo
import com.example.model.SpeedDialEntry
import com.example.telecom.BlockedNumberMatcher
import com.example.telecom.CallStateManager
import com.example.telecom.ColorInCallService
import com.example.telecom.DualSimManager
import com.example.telecom.IncomingCallPermissionHelper
import com.example.telecom.IncomingCallPermissionStatus
import com.example.telecom.OutgoingSimResolution
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

sealed class DialerSubScreen {
    data object None : DialerSubScreen()
    data class ContactDetail(
        val contactId: Long?,
        val fallbackCallLog: CallLogItem? = null
    ) : DialerSubScreen()
    data class ContactForm(
        val initialData: ContactFormData
    ) : DialerSubScreen()
    data object Settings : DialerSubScreen()
    data class PersonalizationStudio(
        val initialCategory: PersonalizationCategory? = null
    ) : DialerSubScreen()
    data object BlockedNumbers : DialerSubScreen()
    data object RecycleBin : DialerSubScreen()
    data class SpeedDial(
        val initialSelectedDigit: Int? = null,
        val returnToSettings: Boolean = true
    ) : DialerSubScreen()
}

data class DialerUiState(
    val selectedBottomTab: Int = 0,
    val subScreen: DialerSubScreen = DialerSubScreen.None,
    val contacts: List<ContactItem> = emptyList(),
    val recentlyViewedContacts: List<ContactItem> = emptyList(),
    val duplicateGroups: List<DuplicateContactGroup> = emptyList(),
    val callLogs: List<CallLogItem> = emptyList(),
    val blockedNumbers: List<BlockedNumberEntry> = emptyList(),
    val recycleBinContacts: List<DeletedContactEntry> = emptyList(),
    val myProfile: ContactFormData = ContactFormData(),
    val simAccounts: List<SimAccountInfo> = emptyList(),
    val selectedSimIndex: Int = 0,
    val outgoingSimPreference: OutgoingSimPreference = OutgoingSimPreference(),
    val dialInput: String = "",
    val formattedDialInput: String = "",
    val isDialPadExpanded: Boolean = true,
    val sortOrder: ContactSortOrder = ContactSortOrder.NAME_ASC,
    val themeMode: AppThemeMode = AppThemeMode.FOLLOW_SYSTEM,
    val ringtones: List<RingtoneOption> = emptyList(),
    val selectedRingtoneTitle: String = "System Default",
    val vibrationEnabled: Boolean = true,
    val lastBackupTimestamp: Long = 0L,
    val lastAppBackupTimestamp: Long = 0L,
    val blockUnknownPrivateEnabled: Boolean = false,
    val pinnedFavorites: List<PinnedFavoriteEntry> = emptyList(),
    val showOnboarding: Boolean = false,
    val hasContactsPermission: Boolean = false,
    val hasWriteContactsPermission: Boolean = false,
    val hasCallLogPermission: Boolean = false,
    val hasCallPhonePermission: Boolean = false,
    val isDefaultDialer: Boolean = false,
    val incomingCallPermissionStatus: IncomingCallPermissionStatus = IncomingCallPermissionStatus(),
    val showFirstLaunchRoleDialog: Boolean = false,
    val speedDialEntries: Map<Int, SpeedDialEntry> = emptyMap(),
    val snackbarMessage: String? = null
)

class DialerViewModel(application: Application) : AndroidViewModel(application) {

    val repository = DialerRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(DialerUiState())
    val uiState: StateFlow<DialerUiState> = _uiState.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val preferenceIoDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val themePrefVersion = AtomicLong(0L)
    private val vibrationPrefVersion = AtomicLong(0L)
    private val ringtonePrefVersion = AtomicLong(0L)
    private val profilePrefVersion = AtomicLong(0L)
    private val sortOrderPrefVersion = AtomicLong(0L)
    private val simPrefVersion = AtomicLong(0L)
    private val blockUnknownPrefVersion = AtomicLong(0L)
    private var observersRegistered = false
    private var refreshJob: Job? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val providerObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            refreshAllData()
        }
    }

    init {
        syncPermissionsAndRoleStatus(checkFirstLaunchPrompt = false)
        refreshAllData(checkFirstLaunchPrompt = true)
    }

    fun syncPermissionsAndRoleStatus(checkFirstLaunchPrompt: Boolean = false) {
        val appContext = getApplication<Application>().applicationContext
        val readContacts = repository.hasPermission(Manifest.permission.READ_CONTACTS)
        val writeContacts = repository.hasPermission(Manifest.permission.WRITE_CONTACTS)
        val readCallLog = repository.hasPermission(Manifest.permission.READ_CALL_LOG)
        val callPhone = repository.hasPermission(Manifest.permission.CALL_PHONE)
        val isDefault = CallStateManager.isDefaultDialer(appContext)
        val incomingPermStatus = IncomingCallPermissionHelper.evaluate(appContext)

        _uiState.update { state ->
            state.copy(
                hasContactsPermission = readContacts,
                hasWriteContactsPermission = writeContacts,
                hasCallLogPermission = readCallLog,
                hasCallPhonePermission = callPhone,
                isDefaultDialer = isDefault,
                incomingCallPermissionStatus = incomingPermStatus,
                showFirstLaunchRoleDialog = state.showFirstLaunchRoleDialog && !isDefault
            )
        }

        if (checkFirstLaunchPrompt && !isDefault) {
            viewModelScope.launch {
                val hasSeenPrompt = withContext(Dispatchers.IO) {
                    repository.hasSeenRolePrompt()
                }
                if (!hasSeenPrompt && !_uiState.value.isDefaultDialer) {
                    _uiState.update { it.copy(showFirstLaunchRoleDialog = true) }
                }
            }
        }

        registerObserversIfPermitted(readContacts, readCallLog)
    }

    private fun registerObserversIfPermitted(readContacts: Boolean, readCallLog: Boolean) {
        if (observersRegistered) return
        val cr = getApplication<Application>().contentResolver
        try {
            if (readContacts) {
                cr.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, providerObserver)
                observersRegistered = true
            }
            if (readCallLog) {
                cr.registerContentObserver(CallLog.Calls.CONTENT_URI, true, providerObserver)
                observersRegistered = true
            }
        } catch (_: Exception) {
        }
    }

    override fun onCleared() {
        super.onCleared()
        if (observersRegistered) {
            try {
                getApplication<Application>().contentResolver.unregisterContentObserver(providerObserver)
            } catch (_: Exception) {
            }
        }
    }

    fun dismissFirstLaunchRoleDialog() {
        _uiState.update { it.copy(showFirstLaunchRoleDialog = false) }
        viewModelScope.launch(preferenceIoDispatcher) {
            repository.markSeenRolePrompt()
        }
    }

    fun refreshAllData(checkFirstLaunchPrompt: Boolean = false) {
        syncPermissionsAndRoleStatus(checkFirstLaunchPrompt = false)
        refreshJob?.cancel()
        val appContext = getApplication<Application>().applicationContext
        val startThemeVer = themePrefVersion.get()
        val startVibrationVer = vibrationPrefVersion.get()
        val startRingtoneVer = ringtonePrefVersion.get()
        val startProfileVer = profilePrefVersion.get()
        val startSortOrderVer = sortOrderPrefVersion.get()
        val startSimPrefVer = simPrefVersion.get()
        val startBlockUnknownVer = blockUnknownPrefVersion.get()
        refreshJob = viewModelScope.launch {
            withContext(Dispatchers.IO) {
                PersonalizationManager.ensureInitialized(appContext)
                val hasCompletedOnboarding = repository.hasCompletedOnboarding()
                val hasSeenRolePrompt = if (checkFirstLaunchPrompt) {
                    repository.hasSeenRolePrompt()
                } else {
                    true
                }
                val simAccounts = repository.loadSimAccounts()
                val outgoingSimPref = repository.getOutgoingSimPreference()
                val myProfile = repository.loadMyProfile()
                val blockedNumbers = repository.loadBlockedNumbers()
                val recycleBin = repository.loadRecycleBinContacts()
                val ringtones = repository.loadSystemRingtones()
                val currentSortOrder = repository.getContactSortOrder()

                // Single pass load of call logs to identify recent numbers, call frequency, SIM labels & blocked indicators
                val rawCallLogs = repository.loadCallLogs(
                    activeSimAccounts = simAccounts,
                    blockedNumbers = blockedNumbers
                )
                val recentNumbers = ArrayList<String>(rawCallLogs.size)
                val freqMap = HashMap<String, Int>(rawCallLogs.size)

                for (log in rawCallLogs) {
                    recentNumbers.add(log.number)
                    val key = repository.normalizePhoneKey(log.number)
                    if (key.isNotEmpty()) {
                        freqMap[key] = (freqMap[key] ?: 0) + 1
                    }
                }

                // Load real contacts enriched with recent-number badges & call frequency
                val contacts = repository.loadContacts(
                    recentNumbersOrdered = recentNumbers,
                    callFrequencyByPhoneKey = freqMap
                )

                // Resolve Recently Viewed Contacts (last 10)
                val recentIds = repository.getRecentlyViewedContactIds()
                val contactsById = contacts.associateBy { it.id }
                val recentlyViewed = recentIds.mapNotNull { contactsById[it] }.take(10)

                // Identify duplicate contacts
                val duplicates = repository.findDuplicateContacts(contacts)

                // Build lookup map by normalized phone key so call logs resolve latest contact names/Ids/photos
                val contactsByPhone = HashMap<String, ContactItem>(contacts.size * 2)
                for (contact in contacts) {
                    for (phone in contact.phones) {
                        val key = repository.normalizePhoneKey(phone.number)
                        if (key.isNotEmpty() && !contactsByPhone.containsKey(key)) {
                            contactsByPhone[key] = contact
                        }
                    }
                }

                // Enrich already-loaded call logs in memory instead of querying CallLog provider twice
                val enrichedCallLogs = repository.enrichCallLogsWithContacts(
                    rawCallLogs = rawCallLogs,
                    contactsByPhoneKey = contactsByPhone
                )

                val themeMode = repository.getThemeMode()
                val selectedRingtoneTitle = repository.getSelectedRingtoneTitle()
                val vibrationEnabled = repository.isVibrationEnabled()
                val lastBackupTimestamp = repository.getLastBackupTimestamp()
                val lastAppBackupTimestamp = repository.getLastAppBackupTimestamp()
                val blockUnknownPrivate = repository.isBlockUnknownPrivateEnabled()
                val rawSpeedDial = repository.loadSpeedDialEntries()
                val enrichedSpeedDial = rawSpeedDial.mapValues { (_, entry) ->
                    val matchedContact = entry.contactId?.let { contactsById[it] }
                        ?: contactsByPhone[repository.normalizePhoneKey(entry.phoneNumber)]
                    if (matchedContact != null) {
                        entry.copy(
                            contactId = matchedContact.id,
                            contactName = matchedContact.displayName.ifBlank { entry.contactName },
                            photoUri = matchedContact.photoUri ?: entry.photoUri
                        )
                    } else {
                        entry
                    }
                }
                val mergedFavorites = buildMergedFavorites(
                    localPinned = repository.loadPinnedFavorites(),
                    contacts = contacts,
                    contactsById = contactsById,
                    contactsByPhone = contactsByPhone,
                    speedDial = enrichedSpeedDial
                )

                val preferredSim = DualSimManager.findPreferredSim(outgoingSimPref, simAccounts)
                    ?: simAccounts.firstOrNull { it.isSystemDefaultOutgoing }
                val resolvedSelectedIndex = if (preferredSim != null) {
                    simAccounts.indexOfFirst { it.accountId == preferredSim.accountId }.coerceAtLeast(0)
                } else {
                    0
                }

                _uiState.update { state ->
                    val shouldShowOnboarding = if (checkFirstLaunchPrompt && !hasCompletedOnboarding) {
                        true
                    } else {
                        state.showOnboarding
                    }
                    val shouldShowPrompt = if (shouldShowOnboarding) {
                        false
                    } else if (checkFirstLaunchPrompt && !state.isDefaultDialer && !hasSeenRolePrompt) {
                        true
                    } else {
                        state.showFirstLaunchRoleDialog && !state.isDefaultDialer
                    }
                    val keepSimPref = simPrefVersion.get() != startSimPrefVer
                    state.copy(
                        contacts = contacts,
                        recentlyViewedContacts = recentlyViewed,
                        duplicateGroups = duplicates,
                        callLogs = enrichedCallLogs,
                        blockedNumbers = blockedNumbers,
                        recycleBinContacts = recycleBin,
                        myProfile = if (profilePrefVersion.get() == startProfileVer) myProfile else state.myProfile,
                        simAccounts = simAccounts,
                        selectedSimIndex = if (keepSimPref) state.selectedSimIndex else resolvedSelectedIndex,
                        outgoingSimPreference = if (keepSimPref) state.outgoingSimPreference else outgoingSimPref,
                        sortOrder = if (sortOrderPrefVersion.get() == startSortOrderVer) currentSortOrder else state.sortOrder,
                        themeMode = if (themePrefVersion.get() == startThemeVer) themeMode else state.themeMode,
                        ringtones = ringtones,
                        selectedRingtoneTitle = if (ringtonePrefVersion.get() == startRingtoneVer) selectedRingtoneTitle else state.selectedRingtoneTitle,
                        vibrationEnabled = if (vibrationPrefVersion.get() == startVibrationVer) vibrationEnabled else state.vibrationEnabled,
                        lastBackupTimestamp = lastBackupTimestamp,
                        lastAppBackupTimestamp = lastAppBackupTimestamp,
                        blockUnknownPrivateEnabled = if (blockUnknownPrefVersion.get() == startBlockUnknownVer) blockUnknownPrivate else state.blockUnknownPrivateEnabled,
                        pinnedFavorites = mergedFavorites,
                        showOnboarding = shouldShowOnboarding,
                        speedDialEntries = enrichedSpeedDial,
                        showFirstLaunchRoleDialog = shouldShowPrompt
                    )
                }
            }
        }
    }

    fun selectBottomTab(tabIndex: Int) {
        val clamped = com.example.ui.components.DialerBottomTab.clampIndex(tabIndex)
        _uiState.update {
            it.copy(
                selectedBottomTab = clamped,
                subScreen = DialerSubScreen.None
            )
        }
    }

    fun openSettingsScreen() {
        _uiState.update { it.copy(subScreen = DialerSubScreen.Settings) }
    }

    fun openPersonalizationStudio(category: PersonalizationCategory? = null) {
        _uiState.update { it.copy(subScreen = DialerSubScreen.PersonalizationStudio(category)) }
    }

    fun openBlockedNumbersScreen() {
        _uiState.update { it.copy(subScreen = DialerSubScreen.BlockedNumbers) }
    }

    fun openRecycleBinScreen() {
        _uiState.update { it.copy(subScreen = DialerSubScreen.RecycleBin) }
    }

    fun setDialInputFromIntent(number: String) {
        val clean = number.trim()
        _uiState.update {
            it.copy(
                selectedBottomTab = 0,
                subScreen = DialerSubScreen.None,
                dialInput = clean,
                formattedDialInput = repository.formatPhoneNumber(clean),
                isDialPadExpanded = true
            )
        }
    }

    fun onPasteDialInput(pasted: String) {
        val filtered = pasted.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        if (filtered.isEmpty()) return
        _uiState.update {
            it.copy(
                dialInput = filtered,
                formattedDialInput = repository.formatPhoneNumber(filtered),
                isDialPadExpanded = true
            )
        }
    }

    fun onDialDigit(digit: Char) {
        val next = _uiState.value.dialInput + digit
        _uiState.update {
            it.copy(
                dialInput = next,
                formattedDialInput = repository.formatPhoneNumber(next),
                isDialPadExpanded = true
            )
        }
        CallStateManager.playLocalKeyTone(digit)
    }

    fun onBackspace() {
        val current = _uiState.value.dialInput
        if (current.isEmpty()) return
        val next = current.dropLast(1)
        _uiState.update {
            it.copy(
                dialInput = next,
                formattedDialInput = repository.formatPhoneNumber(next)
            )
        }
    }

    fun onClearDialInput() {
        _uiState.update {
            it.copy(
                dialInput = "",
                formattedDialInput = ""
            )
        }
    }

    fun toggleDialPad(expanded: Boolean) {
        _uiState.update { it.copy(isDialPadExpanded = expanded) }
    }

    fun openContactDetailById(contactId: Long) {
        val currentState = _uiState.value
        val viewedContact = currentState.contacts.firstOrNull { it.id == contactId }
        val optimisticRecent = if (viewedContact != null) {
            (listOf(viewedContact) + currentState.recentlyViewedContacts.filterNot { it.id == contactId }).take(10)
        } else {
            currentState.recentlyViewedContacts
        }

        _uiState.update {
            it.copy(
                recentlyViewedContacts = optimisticRecent,
                subScreen = DialerSubScreen.ContactDetail(contactId = contactId)
            )
        }

        viewModelScope.launch {
            val persistedRecentIds = withContext(preferenceIoDispatcher) {
                repository.recordRecentlyViewedContact(contactId)
                repository.getRecentlyViewedContactIds()
            }
            _uiState.update { state ->
                val contactsById = state.contacts.associateBy { it.id }
                val recentlyViewed = persistedRecentIds.mapNotNull { contactsById[it] }.take(10)
                state.copy(recentlyViewedContacts = recentlyViewed)
            }
        }
    }

    fun openCallLogDetails(callLogItem: CallLogItem) {
        val matchedContactId = callLogItem.contactId ?: run {
            val targetKey = repository.normalizePhoneKey(callLogItem.number)
            _uiState.value.contacts.firstOrNull { c ->
                c.phones.any { repository.normalizePhoneKey(it.number) == targetKey && targetKey.isNotEmpty() }
            }?.id
        }
        _uiState.update {
            it.copy(
                subScreen = DialerSubScreen.ContactDetail(
                    contactId = matchedContactId,
                    fallbackCallLog = callLogItem
                )
            )
        }
        if (matchedContactId != null && matchedContactId > 0L) {
            viewModelScope.launch(preferenceIoDispatcher) {
                repository.recordRecentlyViewedContact(matchedContactId)
            }
        }
    }

    fun openNewContactForm(prefilledNumber: String = "") {
        _uiState.update {
            it.copy(
                subScreen = DialerSubScreen.ContactForm(
                    initialData = ContactFormData(number = prefilledNumber)
                )
            )
        }
    }

    fun openEditContactForm(contact: ContactItem) {
        val form = ContactFormData(
            contactId = contact.id,
            rawContactId = contact.rawContactId,
            name = contact.displayName,
            phoneticName = contact.phoneticName,
            number = contact.phones.firstOrNull()?.number.orEmpty(),
            secondaryNumber = contact.phones.getOrNull(1)?.number.orEmpty(),
            email = contact.emails.firstOrNull().orEmpty(),
            company = contact.company,
            jobTitle = contact.jobTitle,
            address = contact.address,
            notes = contact.notes,
            photoUri = contact.photoUri,
            customRingtoneUri = contact.customRingtoneUri
        )
        _uiState.update {
            it.copy(subScreen = DialerSubScreen.ContactForm(initialData = form))
        }
    }

    fun navigateBackToMain() {
        _uiState.update { it.copy(subScreen = DialerSubScreen.None) }
    }

    fun saveContact(form: ContactFormData) {
        viewModelScope.launch {
            val result = repository.saveContact(form)
            result.onSuccess { savedContactId ->
                if (savedContactId > 0L) {
                    withContext(preferenceIoDispatcher) {
                        repository.recordRecentlyViewedContact(savedContactId)
                    }
                }
                refreshAllData()
                _uiState.update {
                    it.copy(
                        subScreen = if (savedContactId > 0L) {
                            DialerSubScreen.ContactDetail(contactId = savedContactId)
                        } else {
                            DialerSubScreen.None
                        },
                        snackbarMessage = if (form.contactId != null) {
                            "Contact updated"
                        } else {
                            "Contact saved to device"
                        }
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        snackbarMessage = err.localizedMessage ?: "Failed to save contact"
                    )
                }
            }
        }
    }

    fun toggleFavorite(contact: ContactItem) {
        viewModelScope.launch {
            val targetStarred = !contact.isStarred
            val success = repository.toggleFavorite(contact.id, targetStarred)
            if (success) {
                refreshAllData()
                _uiState.update {
                    it.copy(
                        snackbarMessage = if (targetStarred) {
                            "Added ${contact.displayName} to Favorites"
                        } else {
                            "Removed ${contact.displayName} from Favorites"
                        }
                    )
                }
            } else {
                _uiState.update {
                    it.copy(snackbarMessage = "Grant Contacts write permission to update Favorites.")
                }
            }
        }
    }

    fun setDefaultPhoneNumber(contactId: Long, phoneDataId: Long) {
        viewModelScope.launch {
            val ok = repository.setDefaultNumber(contactId, phoneDataId)
            if (ok) {
                refreshAllData()
            }
        }
    }

    fun updateContactRingtone(
        contact: ContactItem,
        ringtoneUri: String?,
        ringtoneTitle: String
    ) {
        viewModelScope.launch {
            val result = repository.updateContactRingtone(contact.id, ringtoneUri)
            result.onSuccess {
                refreshAllData()
                _uiState.update {
                    it.copy(
                        snackbarMessage = if (ringtoneUri.isNullOrBlank()) {
                            "Contact ringtone reset to Follow system"
                        } else {
                            "Contact ringtone set to $ringtoneTitle"
                        }
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        snackbarMessage = err.localizedMessage ?: "Failed to save contact ringtone"
                    )
                }
            }
        }
    }

    fun moveContactToRecycleBin(contact: ContactItem) {
        viewModelScope.launch {
            val ok = repository.moveContactToRecycleBin(contact)
            if (ok) {
                refreshAllData()
                _uiState.update {
                    it.copy(
                        subScreen = DialerSubScreen.None,
                        snackbarMessage = "Moved \"${contact.displayName}\" to Recycle Bin"
                    )
                }
            } else {
                _uiState.update {
                    it.copy(snackbarMessage = "Unable to delete contact. Check Contacts write permission.")
                }
            }
        }
    }

    fun restoreFromRecycleBin(deletedId: String) {
        viewModelScope.launch {
            val entry = repository.loadRecycleBinContactsAsync().firstOrNull { it.deletedId == deletedId }
            if (entry == null) return@launch
            val result = repository.restoreFromRecycleBin(entry)
            result.onSuccess {
                refreshAllData()
                _uiState.update { it.copy(snackbarMessage = "Contact restored from Recycle Bin") }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(snackbarMessage = err.localizedMessage ?: "Failed to restore contact")
                }
            }
        }
    }

    fun permanentlyDeleteFromRecycleBin(deletedId: String) {
        viewModelScope.launch {
            repository.permanentlyDeleteFromRecycleBinAsync(deletedId)
            refreshAllData()
            _uiState.update { it.copy(snackbarMessage = "Permanently deleted contact") }
        }
    }

    fun emptyRecycleBin() {
        viewModelScope.launch {
            repository.emptyRecycleBinAsync()
            refreshAllData()
            _uiState.update { it.copy(snackbarMessage = "Recycle Bin emptied") }
        }
    }

    fun deleteCallLogEntry(callLogId: Long) {
        viewModelScope.launch {
            val ok = repository.deleteCallLogItem(callLogId)
            if (ok) {
                refreshAllData()
                _uiState.update { it.copy(snackbarMessage = "Call history entry deleted") }
            } else {
                _uiState.update {
                    it.copy(snackbarMessage = "Grant Call Log write permission to delete entries.")
                }
            }
        }
    }

    fun clearAllCallHistory() {
        viewModelScope.launch {
            val ok = repository.clearAllCallHistory()
            refreshAllData()
            _uiState.update {
                it.copy(
                    snackbarMessage = if (ok) {
                        "Call history cleared"
                    } else {
                        "Unable to clear call history"
                    }
                )
            }
        }
    }

    fun changeSortOrder(order: ContactSortOrder) {
        sortOrderPrefVersion.incrementAndGet()
        _uiState.update { it.copy(sortOrder = order) }
        viewModelScope.launch {
            withContext(preferenceIoDispatcher) {
                repository.setContactSortOrder(order)
            }
            refreshAllData()
        }
    }

    fun mergeDuplicateGroup(group: DuplicateContactGroup) {
        viewModelScope.launch {
            val ok = repository.mergeDuplicateContactGroup(group)
            if (ok) {
                refreshAllData()
                _uiState.update { it.copy(snackbarMessage = "Merged duplicate contacts (${group.keyLabel})") }
            } else {
                _uiState.update { it.copy(snackbarMessage = "Unable to merge duplicate contacts") }
            }
        }
    }

    fun mergeAllDuplicateGroups() {
        viewModelScope.launch {
            val groups = _uiState.value.duplicateGroups
            if (groups.isEmpty()) {
                _uiState.update { it.copy(snackbarMessage = "No duplicate contacts found") }
                return@launch
            }
            var mergedCount = 0
            groups.forEach { g ->
                if (repository.mergeDuplicateContactGroup(g)) {
                    mergedCount++
                }
            }
            refreshAllData()
            _uiState.update {
                it.copy(snackbarMessage = "Merged $mergedCount duplicate contact group(s)")
            }
        }
    }

    fun exportContactsToVcfUri(uri: Uri) {
        viewModelScope.launch {
            val result = repository.exportContactsToVcf(uri, _uiState.value.contacts)
            result.onSuccess { count ->
                refreshAllData()
                _uiState.update {
                    it.copy(snackbarMessage = "Exported $count contacts to .vcf backup")
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(snackbarMessage = err.localizedMessage ?: "Failed to export contacts")
                }
            }
        }
    }

    fun importContactsFromVcfUri(uri: Uri) {
        viewModelScope.launch {
            val result = repository.importContactsFromVcf(uri)
            result.onSuccess { count ->
                refreshAllData()
                _uiState.update {
                    it.copy(snackbarMessage = "Imported $count contacts from .vcf file")
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(snackbarMessage = err.localizedMessage ?: "Failed to import contacts")
                }
            }
        }
    }

    fun triggerManualContactsSync() {
        viewModelScope.launch {
            val ts = repository.triggerManualContactsSync()
            refreshAllData()
            _uiState.update {
                it.copy(
                    lastBackupTimestamp = ts,
                    snackbarMessage = "Manual Contacts sync requested"
                )
            }
        }
    }

    fun blockNumber(number: String, label: String = "") {
        viewModelScope.launch {
            val ok = repository.blockNumber(number, label)
            if (ok) {
                val updatedBlocked = repository.loadBlockedNumbers()
                _uiState.update { state ->
                    state.copy(
                        blockedNumbers = updatedBlocked,
                        callLogs = state.callLogs.map { log ->
                            log.copy(
                                isBlockedOrSpam = BlockedNumberMatcher.isCallLogBlocked(
                                    rawNumber = log.number,
                                    direction = log.direction,
                                    blockedEntries = updatedBlocked
                                )
                            )
                        },
                        snackbarMessage = "Blocked $number"
                    )
                }
                refreshAllData()
            } else {
                _uiState.update { it.copy(snackbarMessage = "Unable to block this number") }
            }
        }
    }

    fun unblockNumber(number: String) {
        viewModelScope.launch {
            val ok = repository.unblockNumber(number)
            if (ok) {
                val updatedBlocked = repository.loadBlockedNumbers()
                _uiState.update { state ->
                    state.copy(
                        blockedNumbers = updatedBlocked,
                        callLogs = state.callLogs.map { log ->
                            log.copy(
                                isBlockedOrSpam = BlockedNumberMatcher.isCallLogBlocked(
                                    rawNumber = log.number,
                                    direction = log.direction,
                                    blockedEntries = updatedBlocked
                                )
                            )
                        },
                        snackbarMessage = "Unblocked $number"
                    )
                }
                refreshAllData()
            }
        }
    }

    fun isNumberBlocked(number: String): Boolean {
        return BlockedNumberMatcher.isNumberBlocked(number, _uiState.value.blockedNumbers)
    }

    fun setThemeMode(mode: AppThemeMode) {
        themePrefVersion.incrementAndGet()
        _uiState.update { it.copy(themeMode = mode) }
        val appContext = getApplication<Application>().applicationContext
        viewModelScope.launch(preferenceIoDispatcher) {
            repository.setThemeMode(mode)
            PersonalizationManager.updateThemeModeEverywhere(appContext, mode)
        }
    }

    fun selectRingtone(option: RingtoneOption) {
        ringtonePrefVersion.incrementAndGet()
        _uiState.update {
            it.copy(
                selectedRingtoneTitle = option.title,
                snackbarMessage = "Ringtone set to ${option.title}"
            )
        }
        val appContext = getApplication<Application>().applicationContext
        viewModelScope.launch(preferenceIoDispatcher) {
            repository.setSelectedRingtone(option)
            ColorInCallService.ensureNotificationChannels(appContext)
        }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        vibrationPrefVersion.incrementAndGet()
        _uiState.update { it.copy(vibrationEnabled = enabled) }
        val appContext = getApplication<Application>().applicationContext
        viewModelScope.launch(preferenceIoDispatcher) {
            repository.setVibrationEnabled(enabled)
            ColorInCallService.ensureNotificationChannels(appContext)
        }
    }

    fun saveMyProfile(form: ContactFormData) {
        profilePrefVersion.incrementAndGet()
        _uiState.update {
            it.copy(
                myProfile = form,
                snackbarMessage = "My profile updated"
            )
        }
        viewModelScope.launch(preferenceIoDispatcher) {
            repository.saveMyProfile(form)
        }
    }

    fun openSpeedDialScreen(
        initialSelectedDigit: Int? = null,
        returnToSettings: Boolean = true
    ) {
        _uiState.update {
            it.copy(
                subScreen = DialerSubScreen.SpeedDial(
                    initialSelectedDigit = initialSelectedDigit,
                    returnToSettings = returnToSettings
                )
            )
        }
    }

    fun assignSpeedDial(
        digit: Int,
        phoneNumber: String,
        contactName: String = "",
        contactId: Long? = null,
        photoUri: String? = null
    ) {
        if (digit !in 1..9) return
        val cleanPhone = phoneNumber.trim()
        if (cleanPhone.isEmpty()) {
            clearSpeedDial(digit)
            return
        }
        val entry = SpeedDialEntry(
            digit = digit,
            phoneNumber = cleanPhone,
            contactName = contactName.trim(),
            contactId = contactId,
            photoUri = photoUri
        )
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                repository.saveSpeedDialEntry(entry)
            }
            _uiState.update { state ->
                state.copy(
                    speedDialEntries = updated,
                    snackbarMessage = "Assigned ${entry.displayLabel} to speed dial key $digit"
                )
            }
        }
    }

    fun clearSpeedDial(digit: Int) {
        if (digit !in 1..9) return
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                repository.clearSpeedDialEntry(digit)
            }
            _uiState.update { state ->
                state.copy(
                    speedDialEntries = updated,
                    snackbarMessage = "Cleared speed dial key $digit"
                )
            }
        }
    }

    fun selectDefaultSimPreference(
        mode: OutgoingSimPreferenceMode,
        targetSim: SimAccountInfo? = null
    ) {
        val currentSims = _uiState.value.simAccounts
        val resolvedTarget = targetSim ?: when (mode) {
            OutgoingSimPreferenceMode.SIM_1 -> DualSimManager.findSimForSlot(currentSims, 1)
            OutgoingSimPreferenceMode.SIM_2 -> DualSimManager.findSimForSlot(currentSims, 2)
            else -> null
        }
        val expectedPref = OutgoingSimPreference(
            mode = mode,
            preferredAccountId = when (mode) {
                OutgoingSimPreferenceMode.SIM_1, OutgoingSimPreferenceMode.SIM_2 -> resolvedTarget?.accountId
                else -> null
            },
            preferredSubscriptionId = when (mode) {
                OutgoingSimPreferenceMode.SIM_1, OutgoingSimPreferenceMode.SIM_2 -> resolvedTarget?.subscriptionId
                else -> null
            }
        )
        val summary = DualSimManager.formatPreferenceSummary(expectedPref, currentSims)
        val selectedIndex = resolvedTarget?.let { target ->
            currentSims.indexOfFirst { it.accountId == target.accountId }.coerceAtLeast(0)
        } ?: _uiState.value.selectedSimIndex

        simPrefVersion.incrementAndGet()
        _uiState.update { state ->
            state.copy(
                outgoingSimPreference = expectedPref,
                selectedSimIndex = selectedIndex,
                snackbarMessage = "Default SIM set to $summary"
            )
        }

        viewModelScope.launch(preferenceIoDispatcher) {
            val persisted = repository.saveOutgoingSimPreference(mode, resolvedTarget)
            _uiState.update { state ->
                if (state.outgoingSimPreference.mode == persisted.mode) {
                    state.copy(outgoingSimPreference = persisted)
                } else {
                    state
                }
            }
        }
    }

    fun applyUnavailableSimFallback(fallbackMode: OutgoingSimPreferenceMode) {
        simPrefVersion.incrementAndGet()
        val expectedPref = OutgoingSimPreference(mode = fallbackMode)
        _uiState.update { state ->
            state.copy(outgoingSimPreference = expectedPref)
        }
        viewModelScope.launch(preferenceIoDispatcher) {
            val persisted = repository.saveOutgoingSimPreference(fallbackMode, null)
            _uiState.update { state ->
                if (state.outgoingSimPreference.mode == persisted.mode) {
                    state.copy(outgoingSimPreference = persisted)
                } else {
                    state
                }
            }
        }
    }

    /**
     * Resolves outgoing SIM routing asynchronously on [preferenceIoDispatcher] (off the main thread),
     * refreshing live Telecom/Subscription SIM state before computing routing.
     */
    suspend fun resolveOutgoingCallAsync(rawNumber: String): OutgoingSimResolution {
        val appContext = getApplication<Application>().applicationContext
        val liveSims = kotlinx.coroutines.withContext(preferenceIoDispatcher) {
            DualSimManager.loadActiveSimAccounts(appContext)
        }
        val simsToUse = if (liveSims.isNotEmpty() || DualSimManager.hasReadPhoneStatePermission(appContext)) {
            if (liveSims != _uiState.value.simAccounts) {
                _uiState.update { it.copy(simAccounts = liveSims) }
            }
            liveSims
        } else {
            _uiState.value.simAccounts
        }
        return DualSimManager.resolveOutgoingCallRouting(
            context = appContext,
            rawNumber = rawNumber,
            cachedSims = simsToUse,
            preferenceOverride = _uiState.value.outgoingSimPreference
        )
    }

    /**
     * Non-blocking cached fallback for callers that need immediate resolution without binder IPC.
     */
    fun resolveOutgoingCall(rawNumber: String): OutgoingSimResolution {
        val appContext = getApplication<Application>().applicationContext
        return DualSimManager.resolveOutgoingCallRouting(
            context = appContext,
            rawNumber = rawNumber,
            cachedSims = _uiState.value.simAccounts,
            preferenceOverride = _uiState.value.outgoingSimPreference
        )
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun clearSnackbarMessage() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    /**
     * Resolves a ContactItem for ContactDetailScreen either from saved contacts or an unsaved CallLogItem.
     */
    fun resolveDetailContact(
        contactId: Long?,
        fallbackCallLog: CallLogItem?
    ): Pair<ContactItem?, Boolean> {
        val state = _uiState.value
        if (contactId != null) {
            val found = state.contacts.firstOrNull { it.id == contactId }
            if (found != null) return found to true
        }
        if (fallbackCallLog != null) {
            val numKey = repository.normalizePhoneKey(fallbackCallLog.number)
            val matched = state.contacts.firstOrNull { c ->
                c.phones.any { repository.normalizePhoneKey(it.number) == numKey && numKey.isNotEmpty() }
            }
            if (matched != null) return matched to true

            val unsavedContact = ContactItem(
                id = -1L,
                displayName = fallbackCallLog.displayTitle,
                phones = listOf(
                    PhoneNumberEntry(
                        dataId = 0L,
                        number = fallbackCallLog.formattedNumber.ifBlank { fallbackCallLog.number },
                        normalizedNumber = fallbackCallLog.number,
                        typeLabel = "Mobile",
                        isDefault = true,
                        isRecent = true,
                        location = fallbackCallLog.geocodedLocation
                    )
                )
            )
            return unsavedContact to false
        }
        return null to false
    }

    fun filterCallLogsForContact(contact: ContactItem): List<CallLogItem> {
        val validNumbers = contact.phones
            .map { it.number }
            .filterNot { BlockedNumberMatcher.isUnavailableCallerId(it) }
        if (validNumbers.isEmpty()) return emptyList()
        return _uiState.value.callLogs.filter { log ->
            validNumbers.any { phone -> BlockedNumberMatcher.numbersMatch(log.number, phone) }
        }
    }

    private fun buildMergedFavorites(
        localPinned: List<PinnedFavoriteEntry>,
        contacts: List<ContactItem>,
        contactsById: Map<Long, ContactItem>,
        contactsByPhone: Map<String, ContactItem>,
        speedDial: Map<Int, SpeedDialEntry>
    ): List<PinnedFavoriteEntry> {
        val speedDialDigitByPhone = HashMap<String, Int>()
        speedDial.forEach { (digit, entry) ->
            val key = repository.normalizePhoneKey(entry.phoneNumber)
            if (key.isNotEmpty() && !speedDialDigitByPhone.containsKey(key)) {
                speedDialDigitByPhone[key] = digit
            }
        }
        val merged = LinkedHashMap<String, PinnedFavoriteEntry>()

        // 1. Locally pinned favorites (persisted even without WRITE_CONTACTS)
        for (pin in localPinned) {
            val phoneKey = repository.normalizePhoneKey(pin.phoneNumber).ifBlank { pin.id }
            val matched = pin.contactId?.let { contactsById[it] } ?: contactsByPhone[phoneKey]
            val resolvedEntry = pin.copy(
                contactId = matched?.id ?: pin.contactId,
                displayName = matched?.displayName?.ifBlank { pin.displayName } ?: pin.displayName,
                photoUri = matched?.photoUri ?: pin.photoUri,
                speedDialDigit = speedDialDigitByPhone[phoneKey],
                isSystemStarred = matched?.isStarred == true
            )
            if (!merged.containsKey(phoneKey)) {
                merged[phoneKey] = resolvedEntry
            }
        }

        // 2. Android starred contacts
        for (contact in contacts) {
            if (!contact.isStarred) continue
            val phone = contact.primaryPhone?.trim().orEmpty()
            if (phone.isEmpty()) continue
            val phoneKey = repository.normalizePhoneKey(phone).ifBlank { "contact_${contact.id}" }
            if (!merged.containsKey(phoneKey)) {
                merged[phoneKey] = PinnedFavoriteEntry(
                    id = "contact_${contact.id}",
                    contactId = contact.id,
                    displayName = contact.displayName.ifBlank { phone },
                    phoneNumber = phone,
                    photoUri = contact.photoUri,
                    speedDialDigit = speedDialDigitByPhone[phoneKey],
                    isSystemStarred = true
                )
            }
        }

        return merged.values.toList()
    }

    fun toggleBlockUnknownPrivate(enabled: Boolean) {
        blockUnknownPrefVersion.incrementAndGet()
        _uiState.update {
            it.copy(
                blockUnknownPrivateEnabled = enabled,
                snackbarMessage = if (enabled) {
                    "Unknown & private numbers will be auto-rejected"
                } else {
                    "Unknown & private number blocking turned off"
                }
            )
        }
        viewModelScope.launch(preferenceIoDispatcher) {
            repository.setBlockUnknownPrivateEnabled(enabled)
        }
    }

    fun pinFavoriteContact(contact: ContactItem) {
        val phone = contact.primaryPhone?.trim().orEmpty()
        if (phone.isBlank()) {
            showMessage("This contact has no phone number to pin")
            return
        }
        val entry = PinnedFavoriteEntry(
            id = "contact_${contact.id}",
            contactId = contact.id,
            displayName = contact.displayName.ifBlank { phone },
            phoneNumber = phone,
            photoUri = contact.photoUri
        )
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.pinFavoriteEntry(entry)
                if (!contact.isStarred && repository.hasPermission(Manifest.permission.WRITE_CONTACTS)) {
                    repository.toggleFavorite(contact.id, true)
                }
            }
            showMessage("Pinned ${entry.displayName} to Favorites")
            refreshAllData()
        }
    }

    fun pinFavoriteNumber(displayName: String, phoneNumber: String, photoUri: String? = null, contactId: Long? = null) {
        val cleanPhone = phoneNumber.trim()
        if (cleanPhone.isBlank()) return
        val cleanName = displayName.trim().ifBlank { cleanPhone }
        val entry = PinnedFavoriteEntry(
            id = contactId?.let { "contact_$it" } ?: "num_${repository.normalizePhoneKey(cleanPhone).ifBlank { cleanPhone }}",
            contactId = contactId,
            displayName = cleanName,
            phoneNumber = cleanPhone,
            photoUri = photoUri
        )
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.pinFavoriteEntry(entry)
            }
            showMessage("Pinned $cleanName to Favorites")
            refreshAllData()
        }
    }

    fun unpinFavorite(entry: PinnedFavoriteEntry) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.unpinFavoriteEntry(entry.id)
                repository.unpinFavoriteEntry(entry.phoneNumber)
                val cid = entry.contactId
                if (entry.isSystemStarred && cid != null && repository.hasPermission(Manifest.permission.WRITE_CONTACTS)) {
                    repository.toggleFavorite(cid, false)
                }
            }
            showMessage("Removed ${entry.displayName} from Favorites")
            refreshAllData()
        }
    }

    fun completeOnboarding() {
        _uiState.update { it.copy(showOnboarding = false) }
        viewModelScope.launch(preferenceIoDispatcher) {
            repository.markOnboardingCompleted()
            val seenRolePrompt = repository.hasSeenRolePrompt()
            if (!seenRolePrompt && !_uiState.value.isDefaultDialer) {
                _uiState.update { it.copy(showFirstLaunchRoleDialog = true) }
            }
        }
    }

    fun openOnboardingGuide() {
        _uiState.update {
            it.copy(
                subScreen = DialerSubScreen.None,
                showOnboarding = true
            )
        }
    }

    fun exportAppBackupToUri(uri: Uri) {
        val appContext = getApplication<Application>().applicationContext
        viewModelScope.launch {
            val result = BackupRestoreManager.exportBackupToUri(appContext, repository, uri)
            result.onSuccess { summary ->
                val ts = withContext(Dispatchers.IO) { repository.getLastAppBackupTimestamp() }
                _uiState.update {
                    it.copy(
                        lastAppBackupTimestamp = ts,
                        snackbarMessage = "Backup saved: theme, settings & ${summary.blockedCount} blocked number(s)"
                    )
                }
            }.onFailure { err ->
                showMessage("Backup failed: ${err.localizedMessage ?: "Unable to write file"}")
            }
        }
    }

    fun importAppBackupFromUri(uri: Uri) {
        val appContext = getApplication<Application>().applicationContext
        viewModelScope.launch {
            val result = BackupRestoreManager.importBackupFromUri(appContext, repository, uri)
            result.onSuccess { summary ->
                showMessage(
                    "Restored \"${summary.restoredThemeName}\", settings & ${summary.blockedCount} blocked number(s)"
                )
                refreshAllData()
            }.onFailure { err ->
                showMessage("Restore failed: ${err.localizedMessage ?: "Invalid backup file"}")
            }
        }
    }
}
