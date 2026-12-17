package com.dps.setry.feature.groups.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.dps.setry.core.designsystem.api.SetryButton
import com.dps.setry.core.designsystem.api.SetryButtonSize
import com.dps.setry.core.designsystem.api.SetryButtonStyle
import com.dps.setry.core.designsystem.api.SetryCategoryTile
import com.dps.setry.core.designsystem.api.SetryCheckbox
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryIconButton
import com.dps.setry.core.designsystem.api.SetryIconButtonStyle
import com.dps.setry.core.designsystem.api.SetryInput
import com.dps.setry.core.designsystem.api.SetryPersonRow
import com.dps.setry.core.designsystem.api.SetrySurfaceCard
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.core.model.UserId
import com.dps.setry.domain.group.api.GroupKind
import com.dps.setry.domain.group.api.GroupNameError

// Figma ui v2 › 16 New group.

@Composable
internal fun NewGroupScreen(
    state: NewGroupUiState,
    onClose: () -> Unit,
    onNameChange: (String) -> Unit,
    onKind: (GroupKind) -> Unit,
    onToggle: (UserId) -> Unit,
    onShareInvite: () -> Unit,
    onCreate: () -> Unit,
) {
    val spacing = SetryTheme.spacing
    val c = SetryTheme.colors
    Column(
        Modifier
            .fillMaxSize()
            .background(c.bgCanvas)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.space20, vertical = spacing.space8),
        ) {
            SetryIconButton(
                icon = SetryIcon.X,
                contentDescription = stringResource(R.string.groups_close),
                onClick = onClose,
                style = SetryIconButtonStyle.Subtle,
                modifier = Modifier.align(Alignment.CenterStart),
            )
            Text(
                text = stringResource(R.string.groups_new_title),
                style = SetryTheme.typography.bodyLStrong,
                color = c.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .semantics { heading() },
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.space20, vertical = spacing.space16),
            verticalArrangement = Arrangement.spacedBy(spacing.space24),
        ) {
            SetryInput(
                value = state.name,
                onValueChange = onNameChange,
                label = stringResource(R.string.groups_name_label),
                placeholder = stringResource(R.string.groups_name_placeholder),
                error = when (state.nameError) {
                    GroupNameError.Blank -> stringResource(R.string.groups_name_blank)
                    GroupNameError.TooLong -> stringResource(R.string.groups_name_too_long)
                    null -> null
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            KindPicker(state.kind, onKind)
            WhoIsIn(state, onToggle, onShareInvite)
        }
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = spacing.space20, vertical = spacing.space12),
            verticalArrangement = Arrangement.spacedBy(spacing.space8),
        ) {
            state.failure?.let {
                Text(
                    text = stringResource(it.message),
                    style = SetryTheme.typography.captionRegular,
                    color = c.statusDanger,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            SetryButton(
                text = stringResource(R.string.groups_create_button),
                onClick = onCreate,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun KindPicker(selected: GroupKind, onKind: (GroupKind) -> Unit) {
    val spacing = SetryTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.space12)) {
        Text(stringResource(R.string.groups_kind_label), style = SetryTheme.typography.bodyLStrong, color = SetryTheme.colors.textPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.space8)) {
            GroupKind.entries.forEach { kind ->
                val isSelected = kind == selected
                SetrySurfaceCard(
                    modifier = Modifier
                        .weight(1f)
                        .semantics { this.selected = isSelected },
                    onClick = { onKind(kind) },
                    selected = isSelected,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = spacing.space12),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(spacing.space8),
                    ) {
                        SetryCategoryTile(kind.category)
                        Text(
                            text = stringResource(kind.label),
                            style = SetryTheme.typography.captionStrong,
                            color = SetryTheme.colors.textPrimary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WhoIsIn(state: NewGroupUiState, onToggle: (UserId) -> Unit, onShareInvite: () -> Unit) {
    val spacing = SetryTheme.spacing
    val c = SetryTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(spacing.space12)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = pluralStringResource(R.plurals.groups_who_is_in, state.selected.size, state.selected.size),
                style = SetryTheme.typography.bodyLStrong,
                color = c.textPrimary,
                modifier = Modifier.weight(1f),
            )
            SetryButton(
                text = stringResource(R.string.groups_share_invite),
                onClick = onShareInvite,
                style = SetryButtonStyle.Text,
                size = SetryButtonSize.M,
            )
        }
        when {
            state.friendsLoading -> Unit
            state.friends.isEmpty() -> Text(
                text = stringResource(R.string.groups_no_friends),
                style = SetryTheme.typography.bodyM,
                color = c.textSecondary,
            )
            else -> SetrySurfaceCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = spacing.space16)) {
                    state.friends.forEach { friend ->
                        val id = friend.profile.userId
                        val checked = id in state.selected
                        SetryPersonRow(
                            name = friend.profile.displayName,
                            character = characterFor(id.value),
                            onClick = { onToggle(id) },
                            trailing = { SetryCheckbox(checked = checked, onCheckedChange = null) },
                            modifier = Modifier.semantics { this.selected = checked },
                        )
                    }
                }
            }
        }
        Text(
            text = stringResource(R.string.groups_who_is_in_note),
            style = SetryTheme.typography.captionRegular,
            color = c.textSecondary,
        )
    }
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun NewGroupScreenPreview() {
    SetryTheme {
        NewGroupScreen(
            state = NewGroupUiState(name = "Trip to Paris", friendsLoading = false),
            onClose = {}, onNameChange = {}, onKind = {}, onToggle = {}, onShareInvite = {}, onCreate = {},
        )
    }
}
