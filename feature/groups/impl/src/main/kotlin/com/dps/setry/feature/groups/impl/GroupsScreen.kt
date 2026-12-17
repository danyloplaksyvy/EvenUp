package com.dps.setry.feature.groups.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.dps.setry.core.designsystem.api.SetryEmptyState
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryScene
import com.dps.setry.core.designsystem.api.SetryTheme

/**
 * Groups tab before groups exist (Redesign v2 Phase 1). Only the empty state; creating a group
 * arrives with the Groups backend in Phase 4, so there is no Create a group action yet.
 */
@Composable
internal fun GroupsScreen(onAddExpense: () -> Unit) {
    val spacing = SetryTheme.spacing
    Column(
        Modifier
            .fillMaxSize()
            .background(SetryTheme.colors.bgCanvas)
            .statusBarsPadding(),
    ) {
        Text(
            text = stringResource(R.string.groups_title),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.space20, vertical = spacing.space16)
                .semantics { heading() },
            style = SetryTheme.typography.headingL,
            color = SetryTheme.colors.textPrimary,
        )
        SetryEmptyState(
            scene = SetryScene.FirstGroup,
            title = stringResource(R.string.groups_empty_title),
            body = stringResource(R.string.groups_empty_body),
            actionLabel = stringResource(R.string.groups_add_expense),
            onAction = onAddExpense,
            actionIcon = SetryIcon.Plus,
            modifier = Modifier.weight(1f),
        )
    }
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun GroupsScreenPreview() {
    SetryTheme { GroupsScreen(onAddExpense = {}) }
}
