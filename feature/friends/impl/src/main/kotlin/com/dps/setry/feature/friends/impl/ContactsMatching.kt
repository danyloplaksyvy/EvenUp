package com.dps.setry.feature.friends.impl

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dps.setry.core.designsystem.api.SetryButton
import com.dps.setry.core.designsystem.api.SetryButtonSize
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryPersonRow
import com.dps.setry.core.designsystem.api.SetryPrimaryButton
import com.dps.setry.core.designsystem.api.SetrySettingRow
import com.dps.setry.core.designsystem.api.SetryStatus
import com.dps.setry.core.designsystem.api.SetryStatusPill
import com.dps.setry.core.designsystem.api.SetrySurfaceCard
import com.dps.setry.core.designsystem.api.SetrySwitch
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.core.designsystem.api.SetryTopBar
import com.dps.setry.core.model.UserId
import com.dps.setry.data.balance.api.ContactDiscoveryRepository
import com.dps.setry.data.balance.api.DeviceContactsReader
import com.dps.setry.domain.balance.api.BalanceFailure
import com.dps.setry.domain.balance.api.BalanceResult
import com.dps.setry.domain.balance.api.ContactMatch
import com.dps.setry.domain.balance.api.contactEmailHash
import com.dps.setry.domain.social.api.SendFriendRequestUseCase
import com.dps.setry.domain.social.api.SocialResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal enum class ContactsScan { NotStarted, PermissionDenied, Scanning, Done }

internal data class ContactsMatchingUiState(
    /** Whether others who have the user's email can find them; null while loading. */
    val discoverable: Boolean? = null,
    val discoverableBusy: Boolean = false,
    val scan: ContactsScan = ContactsScan.NotStarted,
    val matches: List<ContactMatch> = emptyList(),
    val requested: Set<UserId> = emptySet(),
    val failure: BalanceFailure? = null,
    val requestFailed: Boolean = false,
)

/**
 * Finding friends from contacts (opt-in on both sides). Emails are read on the device, hashed
 * there, and only the hashes are sent; the server stores none of them.
 */
internal class ContactsMatchingViewModel(
    private val discovery: ContactDiscoveryRepository,
    private val contacts: DeviceContactsReader,
    private val sendRequest: SendFriendRequestUseCase,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ContactsMatchingUiState())
    val state: StateFlow<ContactsMatchingUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            when (val result = discovery.isDiscoverable()) {
                is BalanceResult.Success -> mutableState.update { it.copy(discoverable = result.value) }
                is BalanceResult.Failure -> mutableState.update { it.copy(discoverable = false, failure = result.reason) }
            }
        }
    }

    fun setDiscoverable(enabled: Boolean) {
        if (mutableState.value.discoverableBusy) return
        viewModelScope.launch {
            mutableState.update { it.copy(discoverableBusy = true, failure = null) }
            when (val result = discovery.setDiscoverable(enabled)) {
                is BalanceResult.Success -> mutableState.update {
                    it.copy(discoverable = result.value, discoverableBusy = false)
                }
                is BalanceResult.Failure -> mutableState.update {
                    it.copy(discoverableBusy = false, failure = result.reason)
                }
            }
        }
    }

    fun permissionDenied() = mutableState.update { it.copy(scan = ContactsScan.PermissionDenied) }

    fun scan() {
        if (mutableState.value.scan == ContactsScan.Scanning) return
        viewModelScope.launch {
            mutableState.update { it.copy(scan = ContactsScan.Scanning, failure = null) }
            val hashes = contacts.emails().mapNotNull(::contactEmailHash).distinct()
            val found = linkedMapOf<UserId, ContactMatch>()
            var failure: BalanceFailure? = null
            // The Worker takes up to 1000 hashes a call and limits calls per day, so a large
            // address book is sent in a few bounded batches.
            for (batch in hashes.chunked(MATCH_BATCH).take(MAX_BATCHES)) {
                when (val result = discovery.match(batch)) {
                    is BalanceResult.Success -> result.value.forEach { found[it.person.userId] = it }
                    is BalanceResult.Failure -> { failure = result.reason; break }
                }
            }
            mutableState.update {
                it.copy(scan = ContactsScan.Done, matches = found.values.toList(), failure = failure)
            }
        }
    }

    fun addFriend(userId: UserId) {
        if (userId in mutableState.value.requested) return
        viewModelScope.launch {
            mutableState.update { it.copy(requested = it.requested + userId, requestFailed = false) }
            if (sendRequest(userId) !is SocialResult.Success) {
                mutableState.update { it.copy(requested = it.requested - userId, requestFailed = true) }
            }
        }
    }

    private companion object {
        const val MATCH_BATCH = 1000
        const val MAX_BATCHES = 3
    }
}

@Composable
internal fun ContactsMatchingScreen(
    state: ContactsMatchingUiState,
    onBack: () -> Unit,
    onDiscoverableChange: (Boolean) -> Unit,
    onScan: () -> Unit,
    onPermissionDenied: () -> Unit,
    onAddFriend: (UserId) -> Unit,
) {
    val spacing = SetryTheme.spacing
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onScan() else onPermissionDenied()
    }
    Column(Modifier.fillMaxSize()) {
        SetryTopBar(title = stringResource(R.string.contacts_title), onNavigationClick = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(spacing.space20),
            verticalArrangement = Arrangement.spacedBy(spacing.space16),
        ) {
            item {
                Text(
                    stringResource(R.string.contacts_explanation),
                    style = SetryTheme.typography.bodyM,
                    color = SetryTheme.colors.textSecondary,
                )
            }
            item {
                SetrySurfaceCard(Modifier.fillMaxWidth()) {
                    SetrySettingRow(
                        icon = SetryIcon.Mail,
                        label = stringResource(R.string.contacts_findable),
                        trailing = {
                            SetrySwitch(
                                checked = state.discoverable == true,
                                onCheckedChange = onDiscoverableChange,
                                enabled = state.discoverable != null && !state.discoverableBusy,
                            )
                        },
                    )
                }
            }
            item {
                SetryPrimaryButton(
                    text = stringResource(R.string.contacts_check),
                    onClick = { permission.launch(Manifest.permission.READ_CONTACTS) },
                    enabled = state.scan != ContactsScan.Scanning,
                )
            }
            state.failure?.let { failure ->
                item { Notice(stringResource(failure.contactsMessage())) }
            }
            if (state.requestFailed) item { Notice(stringResource(R.string.contacts_request_failed)) }
            when (state.scan) {
                ContactsScan.NotStarted -> Unit
                ContactsScan.PermissionDenied -> item { Notice(stringResource(R.string.contacts_permission_denied)) }
                ContactsScan.Scanning -> item {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                    }
                }
                ContactsScan.Done -> if (state.matches.isEmpty()) {
                    if (state.failure == null) item { Notice(stringResource(R.string.contacts_none)) }
                } else {
                    item {
                        Text(
                            stringResource(R.string.contacts_found),
                            style = SetryTheme.typography.headingS,
                            color = SetryTheme.colors.textPrimary,
                            modifier = Modifier.semantics { heading() },
                        )
                    }
                    items(state.matches, key = { it.person.userId.value }) { match ->
                        SetryPersonRow(
                            name = match.person.displayName,
                            character = characterFor(match.person.userId.value),
                            detail = "@${match.person.username}",
                            trailing = {
                                when {
                                    match.isFriend -> SetryStatusPill(stringResource(R.string.contacts_already_friends), SetryStatus.Settled)
                                    match.person.userId in state.requested ->
                                        SetryStatusPill(stringResource(R.string.contacts_requested), SetryStatus.Settled)
                                    else -> SetryButton(
                                        text = stringResource(R.string.contacts_add),
                                        onClick = { onAddFriend(match.person.userId) },
                                        size = SetryButtonSize.M,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Notice(text: String) = Text(
    text,
    style = SetryTheme.typography.bodyM,
    color = SetryTheme.colors.textSecondary,
    modifier = Modifier.fillMaxWidth().padding(vertical = SetryTheme.spacing.space4),
)

private fun BalanceFailure.contactsMessage(): Int = when (this) {
    BalanceFailure.Offline -> R.string.contacts_offline
    BalanceFailure.RateLimited -> R.string.contacts_limit
    BalanceFailure.Unavailable -> R.string.contacts_unavailable
    else -> R.string.contacts_failed
}
