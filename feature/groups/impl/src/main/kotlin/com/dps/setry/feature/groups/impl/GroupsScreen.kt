package com.dps.setry.feature.groups.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.dps.setry.core.designsystem.api.SetryAmountTrailing
import com.dps.setry.core.designsystem.api.SetryButton
import com.dps.setry.core.designsystem.api.SetryButtonStyle
import com.dps.setry.core.designsystem.api.SetryEmptyState
import com.dps.setry.core.designsystem.api.SetryGroupRow
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryIconButton
import com.dps.setry.core.designsystem.api.SetryIconButtonStyle
import com.dps.setry.core.designsystem.api.SetryLoadingState
import com.dps.setry.core.designsystem.api.SetryMoneyTone
import com.dps.setry.core.designsystem.api.SetryScene
import com.dps.setry.core.designsystem.api.SetrySearchField
import com.dps.setry.core.designsystem.api.SetryStatus
import com.dps.setry.core.designsystem.api.SetryStatusPill
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.core.designsystem.api.color
import com.dps.setry.domain.balance.api.ConvertedTotal
import com.dps.setry.domain.balance.api.CurrencyAmount
import com.dps.setry.domain.group.api.GroupFailure
import com.dps.setry.domain.group.api.GroupId
import com.dps.setry.domain.group.api.GroupKind
import com.dps.setry.domain.group.api.GroupStanding
import com.dps.setry.domain.group.api.GroupSummary
import com.dps.setry.domain.group.api.GroupsOverview

// Figma ui v2 › 15 Groups. Without groups, the "first group" empty state.

@Composable
internal fun GroupsScreen(
    state: GroupsUiState,
    onNewGroup: () -> Unit,
    onSignIn: () -> Unit,
    onGroup: (GroupId) -> Unit,
    onSearch: () -> Unit,
    onQuery: (String) -> Unit,
    onRetry: () -> Unit,
) {
    val spacing = SetryTheme.spacing
    val c = SetryTheme.colors
    val groups = state.overview?.groups.orEmpty()
    Column(
        Modifier
            .fillMaxSize()
            .background(c.bgCanvas)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.space20, vertical = spacing.space12),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.space12),
        ) {
            Text(
                text = stringResource(R.string.groups_title),
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
                style = SetryTheme.typography.headingL,
                color = c.textPrimary,
            )
            if (state.signedIn && groups.isNotEmpty()) {
                SetryIconButton(
                    icon = SetryIcon.Search,
                    contentDescription = stringResource(R.string.groups_search),
                    onClick = onSearch,
                    style = SetryIconButtonStyle.Subtle,
                )
            }
            SetryIconButton(
                icon = SetryIcon.Plus,
                contentDescription = stringResource(R.string.groups_new),
                onClick = if (state.signedIn) onNewGroup else onSignIn,
                style = SetryIconButtonStyle.Primary,
            )
        }
        when {
            !state.signedIn -> FirstGroup(onAction = onSignIn, Modifier.weight(1f))
            state.isLoading && state.overview == null -> SetryLoadingState(stringResource(R.string.groups_loading))
            state.overview == null && state.failure != null -> FailureMessage(state.failure, onRetry)
            groups.isEmpty() -> FirstGroup(onAction = onNewGroup, Modifier.weight(1f))
            else -> LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = spacing.space20,
                    end = spacing.space20,
                    bottom = spacing.space24,
                ),
                verticalArrangement = Arrangement.spacedBy(spacing.space12),
            ) {
                if (state.searching) {
                    item {
                        SetrySearchField(
                            value = state.query,
                            onValueChange = onQuery,
                            placeholder = stringResource(R.string.groups_search_placeholder),
                            clearContentDescription = stringResource(R.string.groups_search_clear),
                        )
                    }
                }
                item { OverallHeadline(state.standing) }
                if (state.failure != null) {
                    item {
                        Text(
                            text = stringResource(state.failure.message),
                            style = SetryTheme.typography.captionRegular,
                            color = c.textSecondary,
                        )
                    }
                }
                items(state.visibleGroups, key = { it.id.value }) { group ->
                    GroupListRow(group, onClick = { onGroup(group.id) })
                }
            }
        }
    }
}

@Composable
private fun FirstGroup(onAction: () -> Unit, modifier: Modifier = Modifier) {
    SetryEmptyState(
        scene = SetryScene.FirstGroup,
        title = stringResource(R.string.groups_empty_title),
        body = stringResource(R.string.groups_empty_body),
        actionLabel = stringResource(R.string.groups_create),
        onAction = onAction,
        actionIcon = SetryIcon.Plus,
        modifier = modifier,
    )
}

@Composable
private fun FailureMessage(failure: GroupFailure, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(SetryTheme.spacing.space24),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
    ) {
        Text(stringResource(failure.message), style = SetryTheme.typography.bodyL, color = SetryTheme.colors.textSecondary)
        SetryButton(stringResource(R.string.groups_retry), onClick = onRetry, style = SetryButtonStyle.Secondary)
    }
}

/** "Overall you get back $74.50" (or "you owe"); nothing when all square. */
@Composable
private fun OverallHeadline(standing: GroupStanding?) {
    val (label, amount, tone) = when (standing) {
        is GroupStanding.GetBack -> Triple(R.string.groups_overall_get_back, standing.total.label(), SetryMoneyTone.Owed)
        is GroupStanding.YouOwe -> Triple(R.string.groups_overall_you_owe, standing.total.label(), SetryMoneyTone.Owe)
        is GroupStanding.Unconverted -> Triple(R.string.groups_overall_mixed, standing.balances.joined(), SetryMoneyTone.Neutral)
        GroupStanding.AllSquare, null -> return
    }
    Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
        Text(stringResource(label), style = SetryTheme.typography.bodyL, color = SetryTheme.colors.textSecondary)
        Text(amount, style = SetryTheme.typography.displayTitle, color = tone.color())
    }
}

@Composable
private fun GroupListRow(group: GroupSummary, onClick: () -> Unit) {
    val detail = stringResource(R.string.groups_row_detail, peopleCount(group.memberCount), relativeDay(group.updatedAtEpochMillis))
    SetryGroupRow(
        name = group.name,
        detail = detail,
        category = group.kind.category,
        onClick = onClick,
        trailing = { GroupTrailing(group) },
    )
}

@Composable
private fun GroupTrailing(group: GroupSummary) {
    val total = group.total
    val single = group.balances.singleOrNull()
    val sign = total?.amountMinor ?: single?.amountMinor
    when {
        group.settled -> SetryStatusPill(stringResource(R.string.groups_settled), SetryStatus.Settled)
        sign == null || sign == 0L -> Text(
            text = stringResource(R.string.groups_mixed),
            style = SetryTheme.typography.bodyM,
            color = SetryTheme.colors.textSecondary,
        )
        else -> {
            val amount = total?.label() ?: listOfNotNull(single).joined()
            if (sign > 0) {
                SetryAmountTrailing(stringResource(R.string.groups_you_get_back), amount, SetryMoneyTone.Owed)
            } else {
                SetryAmountTrailing(stringResource(R.string.groups_you_owe), amount, SetryMoneyTone.Owe)
            }
        }
    }
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun GroupsScreenPreview() {
    val groups = listOf(
        GroupSummary(
            GroupId("g1"), "Trip to Paris", GroupKind.Trip, 5, System.currentTimeMillis(),
            listOf(CurrencyAmount("USD", 8650)), ConvertedTotal("USD", 8650, false),
        ),
        GroupSummary(
            GroupId("g2"), "Gift for Helen", GroupKind.Gift, 4, System.currentTimeMillis(),
            listOf(CurrencyAmount("USD", -1200)), ConvertedTotal("USD", -1200, false),
        ),
        GroupSummary(GroupId("g3"), "Birthday party", GroupKind.Dinner, 8, 0, emptyList(), null),
    )
    SetryTheme {
        GroupsScreen(
            state = GroupsUiState(
                isLoading = false,
                overview = GroupsOverview("USD", groups, null),
                standing = GroupStanding.GetBack(ConvertedTotal("USD", 7450, false)),
            ),
            onNewGroup = {}, onSignIn = {}, onGroup = {}, onSearch = {}, onQuery = {}, onRetry = {},
        )
    }
}
