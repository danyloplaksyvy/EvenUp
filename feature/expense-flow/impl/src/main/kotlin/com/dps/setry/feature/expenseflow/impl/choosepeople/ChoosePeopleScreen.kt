package com.dps.setry.feature.expenseflow.impl.choosepeople

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dps.setry.core.designsystem.api.SetryBottomActionBar
import com.dps.setry.core.designsystem.api.SetryPinnedTopBarScaffold
import com.dps.setry.core.designsystem.api.SetryErrorState
import com.dps.setry.core.designsystem.api.SetryIconButton
import com.dps.setry.core.designsystem.api.SetryLoadingState
import com.dps.setry.core.designsystem.api.SetryParticipantAvatar
import com.dps.setry.core.designsystem.api.SetryTextButton
import com.dps.setry.core.designsystem.api.SetryTextField
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.core.designsystem.api.SetryValidationMessage
import com.dps.setry.feature.expenseflow.impl.R

@Composable
fun ChoosePeopleScreen(
    uiState: ChoosePeopleUiState,
    onEvent: (ChoosePeopleUiEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    SetryPinnedTopBarScaffold(
        title = "Who was involved?",
        onNavigationClick = { onEvent(ChoosePeopleUiEvent.BackClick) },
        modifier = modifier.fillMaxSize(),
        bottomBar = {
            if (!uiState.isLoading && !uiState.missingDraft) {
                SetryBottomActionBar(
                    primaryText = if (uiState.isSaving) "Saving..." else uiState.footerPrimaryLabel,
                    onPrimaryClick = { onEvent(ChoosePeopleUiEvent.ContinueClick) },
                    modifier = Modifier.semantics {
                        contentDescription = uiState.footerContentDescription
                    },
                    primaryEnabled = uiState.canContinue,
                )
            }
        },
    ) { innerPadding ->
        when {
            uiState.isLoading -> SetryLoadingState(
                message = "Loading people...",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )
            uiState.missingDraft -> SetryErrorState(
                title = "Expense unavailable",
                message = uiState.submitError ?: "Start a receipt before adding people.",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                retryText = "Go back",
                onRetryClick = { onEvent(ChoosePeopleUiEvent.BackClick) },
            )
            else -> ChoosePeopleContent(
                uiState = uiState,
                onEvent = onEvent,
                contentPadding = innerPadding,
            )
        }
    }
}

@Composable
private fun ChoosePeopleContent(
    uiState: ChoosePeopleUiState,
    onEvent: (ChoosePeopleUiEvent) -> Unit,
    contentPadding: PaddingValues,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = SetryTheme.spacing.space20)
            .padding(top = SetryTheme.spacing.space16, bottom = SetryTheme.spacing.space24),
        verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space24),
    ) {
        PeopleInvolvedSection(uiState = uiState, onEvent = onEvent)
        SearchPeopleSection(uiState = uiState, onEvent = onEvent)
        SelfSuggestionSection(uiState = uiState, onEvent = onEvent)
        FriendSuggestionsSection(
            title = stringResource(R.string.choose_people_recent_friends),
            suggestions = uiState.recentFriendSuggestions,
            onEvent = onEvent,
        )
        FriendSuggestionsSection(
            title = stringResource(R.string.choose_people_other_friends),
            suggestions = uiState.otherFriendSuggestions,
            onEvent = onEvent,
        )
        RemoteSuggestionSection(uiState = uiState, onEvent = onEvent)
        SavedSuggestionsSection(uiState = uiState, onEvent = onEvent)
        ManualGuestSection(uiState = uiState, onEvent = onEvent)
        if (uiState.convertedFriendNames.isNotEmpty()) {
            SetryValidationMessage(
                message = pluralStringResource(
                    R.plurals.choose_people_converted_friend_notice,
                    uiState.convertedFriendNames.size,
                    uiState.convertedFriendNames.joinToString(),
                ),
            )
        }
        if (uiState.socialOffline) {
            Text(
                text = stringResource(R.string.choose_people_offline),
                style = SetryTheme.typography.bodySmall,
                color = SetryTheme.colors.textSecondary,
            )
        }
        uiState.socialMessage?.let { message -> SetryValidationMessage(message = message) }
        uiState.submitError?.let { error ->
            SetryValidationMessage(message = error)
        }
    }
}

@Composable
private fun PeopleInvolvedSection(
    uiState: ChoosePeopleUiState,
    onEvent: (ChoosePeopleUiEvent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12)) {
        SectionHeader(title = "People involved", detail = uiState.selectedCountLabel)
        AnimatedVisibility(visible = uiState.selectedParticipants.isNotEmpty()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
                contentPadding = PaddingValues(start = SetryTheme.spacing.space4, end = SetryTheme.spacing.space32),
            ) {
                items(
                    items = uiState.selectedParticipants,
                    key = { participant -> participant.id },
                ) { participant ->
                    AnimatedSelectedParticipantItem(
                        participant = participant,
                        onSetPayer = { onEvent(ChoosePeopleUiEvent.PayerSelected(participant.id)) },
                        onRemove = { onEvent(ChoosePeopleUiEvent.RemoveParticipantClick(participant.id)) },
                    )
                }
            }
        }
        if (uiState.shouldShowHelperText) {
            Text(
                text = uiState.helperText,
                style = SetryTheme.typography.bodySmall,
                color = SetryTheme.colors.textSecondary,
            )
        }
        uiState.fieldErrors["participants"]?.let { error ->
            SetryValidationMessage(message = error)
        }
        uiState.fieldErrors["payer"]?.let { error ->
            SetryValidationMessage(message = error)
        }
    }
}

@Composable
private fun AnimatedSelectedParticipantItem(
    participant: SelectedParticipantUiState,
    onSetPayer: () -> Unit,
    onRemove: () -> Unit,
) {
    AnimatedRemoveContainer(
        enter = fadeIn(participantEnterSpec()) +
            slideInHorizontally(
                animationSpec = participantEnterSpec(),
                initialOffsetX = { it / 2 },
            ) +
            expandHorizontally(
                animationSpec = participantEnterSpec(),
                expandFrom = Alignment.Start,
            ),
        exit = fadeOut(participantExitSpec()) +
            slideOutHorizontally(
                animationSpec = participantExitSpec(),
                targetOffsetX = { -it / 2 },
            ) +
            shrinkHorizontally(
                animationSpec = participantExitSpec(),
                shrinkTowards = Alignment.Start,
            ),
        onRemoved = onRemove,
    ) { removeWithAnimation ->
        SelectedParticipantItem(
            participant = participant,
            onSetPayer = onSetPayer,
            onRemove = removeWithAnimation,
        )
    }
}

@Composable
private fun SelectedParticipantItem(
    participant: SelectedParticipantUiState,
    onSetPayer: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .widthIn(min = 124.dp, max = 176.dp)
            .clickable(onClick = onSetPayer)
            .semantics {
                role = Role.Button
                selected = participant.isPayer
                contentDescription = participant.setPayerContentDescription
            },
        shape = SetryTheme.shapes.input,
        color = SetryTheme.colors.surfaceElevated,
        contentColor = SetryTheme.colors.textPrimary,
        border = BorderStroke(
            width = 1.dp,
            color = if (participant.isPayer) SetryTheme.colors.primary else SetryTheme.colors.border,
        ),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = SetryTheme.spacing.space12,
                vertical = SetryTheme.spacing.space8,
            ),
            horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SetryParticipantAvatar(
                name = participant.name,
                colorIndex = participant.colorIndex,
                selected = false,
                modifier = Modifier.size(32.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space4),
            ) {
                Text(
                    text = participant.name,
                    style = SetryTheme.typography.bodySmall,
                    color = SetryTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = participant.sourceLabel,
                    style = SetryTheme.typography.caption,
                    color = SetryTheme.colors.textSecondary,
                    maxLines = 1,
                )
                PayerStatusPill(label = participant.payerActionLabel, isPayer = participant.isPayer)
            }
            SetryIconButton(
                contentDescription = participant.removeContentDescription,
                onClick = onRemove,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = null,
                    tint = SetryTheme.colors.textSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun PayerStatusPill(
    label: String,
    isPayer: Boolean,
) {
    Surface(
        shape = SetryTheme.shapes.chip,
        color = SetryTheme.colors.surface,
        contentColor = if (isPayer) SetryTheme.colors.textPrimary else SetryTheme.colors.textSecondary,
        border = BorderStroke(
            width = 1.dp,
            color = SetryTheme.colors.divider,
        ),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(
                horizontal = SetryTheme.spacing.space8,
                vertical = SetryTheme.spacing.space4,
            ),
            style = SetryTheme.typography.caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SearchPeopleSection(
    uiState: ChoosePeopleUiState,
    onEvent: (ChoosePeopleUiEvent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8)) {
        SetryTextField(
            value = uiState.participantNameInput,
            onValueChange = { onEvent(ChoosePeopleUiEvent.ParticipantNameInputChanged(it)) },
            label = "Search or add a person",
            isError = uiState.fieldErrors.containsKey("participantName"),
            supportingText = uiState.fieldErrors["participantName"],
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(
                onDone = {
                    if (uiState.typedAddLabel != null) {
                        onEvent(ChoosePeopleUiEvent.AddParticipantClick)
                    }
                },
            ),
            leadingContent = {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = SetryTheme.colors.textSecondary,
                )
            },
        )
    }
}

@Composable
private fun SelfSuggestionSection(
    uiState: ChoosePeopleUiState,
    onEvent: (ChoosePeopleUiEvent) -> Unit,
) {
    val suggestion = uiState.selfSuggestion ?: return
    Column(verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12)) {
        SectionHeader(title = stringResource(R.string.choose_people_you))
        SocialSuggestionRow(
            suggestion = suggestion,
            supportingText = suggestion.username.takeIf(String::isNotBlank)?.let {
                stringResource(R.string.choose_people_username_you, it)
            } ?: stringResource(R.string.choose_people_you),
            actionLabel = stringResource(R.string.choose_people_add),
            onAction = { onEvent(ChoosePeopleUiEvent.AddSelfClick(suggestion.userId)) },
        )
    }
}

@Composable
private fun FriendSuggestionsSection(
    title: String,
    suggestions: List<SocialPersonSuggestionUiState>,
    onEvent: (ChoosePeopleUiEvent) -> Unit,
) {
    if (suggestions.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12)) {
        SectionHeader(title = title)
        suggestions.forEach { suggestion ->
            key(suggestion.userId) {
                SocialSuggestionRow(
                    suggestion = suggestion,
                    supportingText = stringResource(R.string.choose_people_username_friend, suggestion.username),
                    actionLabel = stringResource(R.string.choose_people_add),
                    onAction = { onEvent(ChoosePeopleUiEvent.AddFriendClick(suggestion.userId)) },
                )
            }
        }
    }
}

@Composable
private fun RemoteSuggestionSection(
    uiState: ChoosePeopleUiState,
    onEvent: (ChoosePeopleUiEvent) -> Unit,
) {
    if (uiState.isRemoteSearching) {
        Text(
            text = stringResource(R.string.choose_people_searching_setry),
            style = SetryTheme.typography.bodySmall,
            color = SetryTheme.colors.textSecondary,
        )
    }
    val suggestion = uiState.remoteSuggestion ?: return
    Column(verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8)) {
        SectionHeader(title = stringResource(R.string.choose_people_setry_account))
        SocialSuggestionRow(
            suggestion = suggestion,
            supportingText = if (suggestion.isFriend) {
                stringResource(R.string.choose_people_username_friend, suggestion.username)
            } else {
                stringResource(R.string.choose_people_username_registered_guest, suggestion.username)
            },
            actionLabel = if (suggestion.isFriend) {
                stringResource(R.string.choose_people_add_friend)
            } else {
                stringResource(R.string.choose_people_add_guest)
            },
            onAction = {
                onEvent(
                    if (suggestion.isFriend) ChoosePeopleUiEvent.AddFriendClick(suggestion.userId)
                    else ChoosePeopleUiEvent.AddRegisteredGuestClick(suggestion.userId),
                )
            },
        )
        if (!suggestion.isFriend) {
            Text(
                text = stringResource(R.string.choose_people_registered_guest_explanation),
                style = SetryTheme.typography.caption,
                color = SetryTheme.colors.textSecondary,
            )
            if (suggestion.relationshipState == com.dps.setry.domain.social.api.RelationshipState.NONE) {
                SetryTextButton(
                    text = stringResource(R.string.choose_people_send_friend_request),
                    onClick = { onEvent(ChoosePeopleUiEvent.SendGuestFriendRequestClick(suggestion.userId)) },
                )
            }
        }
    }
}

@Composable
private fun SocialSuggestionRow(
    suggestion: SocialPersonSuggestionUiState,
    supportingText: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onAction)
            .semantics {
                role = Role.Button
                contentDescription = "$actionLabel ${suggestion.name}, $supportingText"
            }
            .padding(vertical = SetryTheme.spacing.space4),
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SetryParticipantAvatar(
            name = suggestion.name,
            colorIndex = suggestion.userId.hashCode(),
            modifier = Modifier.size(42.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = suggestion.name,
                style = SetryTheme.typography.bodyStrong,
                color = SetryTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = supportingText,
                style = SetryTheme.typography.caption,
                color = SetryTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        SetryTextButton(text = actionLabel, onClick = onAction)
    }
}

@Composable
private fun ManualGuestSection(
    uiState: ChoosePeopleUiState,
    onEvent: (ChoosePeopleUiEvent) -> Unit,
) {
    val label = uiState.typedAddLabel ?: return
    Column(verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8)) {
        SectionHeader(title = stringResource(R.string.choose_people_manual_entry))
        SetryTextButton(text = label, onClick = { onEvent(ChoosePeopleUiEvent.AddParticipantClick) })
    }
}

@Composable
private fun SavedSuggestionsSection(
    uiState: ChoosePeopleUiState,
    onEvent: (ChoosePeopleUiEvent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12)) {
        SectionHeader(title = "Saved names")
        if (uiState.savedSuggestions.isEmpty()) {
            Text(
                text = if (uiState.participantNameInput.isBlank()) {
                    "Saved names will appear here after you add people."
                } else {
                    "No saved people match this search."
                },
                style = SetryTheme.typography.bodySmall,
                color = SetryTheme.colors.textSecondary,
            )
        } else {
            uiState.savedSuggestions.forEach { suggestion ->
                key(suggestion.name.lowercase()) {
                    AnimatedSavedSuggestionRow(
                        suggestion = suggestion,
                        onAdd = { onEvent(ChoosePeopleUiEvent.AddSavedParticipantClick(suggestion.name)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AnimatedSavedSuggestionRow(
    suggestion: SavedParticipantSuggestionUiState,
    onAdd: () -> Unit,
) {
    AnimatedRemoveContainer(
        enter = fadeIn(participantEnterSpec()) +
            slideInHorizontally(
                animationSpec = participantEnterSpec(),
                initialOffsetX = { it / 3 },
            ) +
            expandVertically(animationSpec = participantEnterSpec()),
        exit = fadeOut(participantExitSpec()) +
            slideOutHorizontally(
                animationSpec = participantExitSpec(),
                targetOffsetX = { -it / 3 },
            ) +
            shrinkVertically(animationSpec = participantExitSpec()),
        onRemoved = onAdd,
    ) { addWithAnimation ->
        SavedSuggestionRow(
            suggestion = suggestion,
            onAdd = addWithAnimation,
        )
    }
}

@Composable
private fun SavedSuggestionRow(
    suggestion: SavedParticipantSuggestionUiState,
    onAdd: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onAdd)
            .semantics {
                role = Role.Button
                contentDescription = "Add ${suggestion.name}"
            }
            .padding(vertical = SetryTheme.spacing.space4),
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SetryParticipantAvatar(
            name = suggestion.name,
            colorIndex = suggestion.colorIndex,
            modifier = Modifier.size(42.dp),
        )
        Text(
            text = suggestion.name,
            modifier = Modifier.weight(1f),
            style = SetryTheme.typography.bodyStrong,
            color = SetryTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        SetryIconButton(
            contentDescription = "Add ${suggestion.name}",
            onClick = onAdd,
            modifier = Modifier.size(40.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = null,
                tint = SetryTheme.colors.textPrimary,
            )
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    detail: String = "",
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = SetryTheme.typography.sectionTitle,
            color = SetryTheme.colors.textSecondary,
        )
        if (detail.isNotBlank()) {
            Surface(
                shape = SetryTheme.shapes.chip,
                color = SetryTheme.colors.surface,
                contentColor = SetryTheme.colors.textSecondary,
                border = BorderStroke(1.dp, SetryTheme.colors.divider),
            ) {
                Text(
                    text = detail,
                    modifier = Modifier.padding(
                        horizontal = SetryTheme.spacing.space8,
                        vertical = SetryTheme.spacing.space4,
                    ),
                    style = SetryTheme.typography.caption,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun AnimatedRemoveContainer(
    enter: androidx.compose.animation.EnterTransition,
    exit: androidx.compose.animation.ExitTransition,
    onRemoved: () -> Unit,
    content: @Composable (removeWithAnimation: () -> Unit) -> Unit,
) {
    val latestOnRemoved = rememberUpdatedState(onRemoved)
    val visibleState = remember {
        MutableTransitionState(false).apply { targetState = true }
    }

    LaunchedEffect(visibleState.isIdle, visibleState.currentState, visibleState.targetState) {
        if (visibleState.isIdle && !visibleState.currentState && !visibleState.targetState) {
            latestOnRemoved.value()
        }
    }

    AnimatedVisibility(
        visibleState = visibleState,
        enter = enter,
        exit = exit,
    ) {
        content {
            visibleState.targetState = false
        }
    }
}

private fun <T> participantEnterSpec() = tween<T>(
    durationMillis = 180,
    easing = FastOutSlowInEasing,
)

private fun <T> participantExitSpec() = tween<T>(
    durationMillis = 140,
    easing = FastOutSlowInEasing,
)
