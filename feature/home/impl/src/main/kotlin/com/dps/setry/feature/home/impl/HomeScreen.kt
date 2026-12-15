package com.dps.setry.feature.home.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.dps.setry.core.designsystem.api.SetryAvatarSize
import com.dps.setry.core.designsystem.api.SetryCharacter
import com.dps.setry.core.designsystem.api.SetryCharacterAvatar
import com.dps.setry.core.designsystem.api.SetryEmptyState
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryIconButton
import com.dps.setry.core.designsystem.api.SetryIconButtonStyle
import com.dps.setry.core.designsystem.api.SetryLightStatusBarIcons
import com.dps.setry.core.designsystem.api.SetryScene
import com.dps.setry.core.designsystem.api.SetryTheme

/** Default avatar before sign-in; Clover is the Figma Home character. */
private val DefaultCharacter = SetryCharacter.Clover

@Composable
internal fun HomeScreen(
    state: HomeUiState,
    onProfile: () -> Unit,
    onActivity: () -> Unit,
    onAddExpense: () -> Unit,
) {
    SetryLightStatusBarIcons()
    Column(
        Modifier
            .fillMaxSize()
            .background(SetryTheme.colors.bgCanvas),
    ) {
        HomeHeader(state, onProfile, onActivity)
        SetryEmptyState(
            scene = SetryScene.FirstGroup,
            title = stringResource(R.string.home_empty_title),
            body = stringResource(R.string.home_empty_body),
            actionLabel = stringResource(R.string.home_add_expense),
            onAction = onAddExpense,
            actionIcon = SetryIcon.Plus,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun HomeHeader(state: HomeUiState, onProfile: () -> Unit, onActivity: () -> Unit) {
    val spacing = SetryTheme.spacing
    val character = state.characterKey?.let(SetryCharacter::forKey) ?: DefaultCharacter
    val profileLabel = stringResource(R.string.home_open_profile)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SetryTheme.colors.bgBrand)
            .statusBarsPadding()
            .padding(
                start = spacing.space20,
                end = spacing.space20,
                top = spacing.space8,
                bottom = spacing.space24,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(CircleShape)
                .clickable(onClickLabel = profileLabel, role = Role.Button, onClick = onProfile),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SetryCharacterAvatar(character = character, size = SetryAvatarSize.M)
            Spacer(Modifier.width(spacing.space12))
            Text(
                text = state.firstName?.let { stringResource(R.string.home_greeting, it) }
                    ?: stringResource(R.string.home_greeting_anonymous),
                modifier = Modifier.semantics { heading() },
                style = SetryTheme.typography.headingS,
                color = SetryTheme.colors.textPrimary,
                maxLines = 1,
            )
        }
        SetryIconButton(
            icon = SetryIcon.Bell,
            contentDescription = if (state.activityUnreadCount > 0) {
                pluralStringResource(
                    R.plurals.home_activity_unread,
                    state.activityUnreadCount,
                    state.activityUnreadCount,
                )
            } else {
                stringResource(R.string.home_activity)
            },
            onClick = onActivity,
            style = SetryIconButtonStyle.Surface,
            badgeCount = state.activityUnreadCount,
        )
    }
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun HomeScreenPreview() {
    SetryTheme {
        HomeScreen(
            state = HomeUiState(firstName = "Olha", characterKey = null, activityUnreadCount = 3),
            onProfile = {},
            onActivity = {},
            onAddExpense = {},
        )
    }
}
