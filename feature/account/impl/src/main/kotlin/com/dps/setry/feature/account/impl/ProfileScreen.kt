package com.dps.setry.feature.account.impl

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.dps.setry.core.designsystem.api.SetryBottomSheet
import com.dps.setry.core.designsystem.api.SetryButton
import com.dps.setry.core.designsystem.api.SetryButtonSize
import com.dps.setry.core.designsystem.api.SetryButtonStyle
import com.dps.setry.core.designsystem.api.SetryCharacter
import com.dps.setry.core.designsystem.api.SetryCharacterAvatar
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryIconButton
import com.dps.setry.core.designsystem.api.SetryIconButtonStyle
import com.dps.setry.core.designsystem.api.SetryIconImage
import com.dps.setry.core.designsystem.api.SetryPersonPick
import com.dps.setry.core.designsystem.api.SetryProBanner
import com.dps.setry.core.designsystem.api.SetrySettingRow
import com.dps.setry.core.designsystem.api.SetrySurfaceCard
import com.dps.setry.core.designsystem.api.SetrySwitch
import com.dps.setry.core.designsystem.api.SetryRadio
import com.dps.setry.core.designsystem.api.SetryStatus
import com.dps.setry.core.designsystem.api.SetryStatusPill
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.domain.account.api.Profile
import java.util.Currency
import java.util.Locale

/** Profile for a ready account (Figma 27). The dark theme and Help wait for later phases. */
@Composable
internal fun ProfileContent(
    profile: Profile,
    email: String?,
    settings: ProfileSettingsUiState,
    offline: Boolean,
    busy: Boolean,
    onPickCharacter: (String, () -> Unit) -> Unit,
    onNotifications: (Boolean) -> Unit,
    onCurrency: (String) -> Unit,
    onPro: () -> Unit,
    onEditProfile: () -> Unit,
    onDarkTheme: (Boolean) -> Unit = {},
    onBlockedUsers: () -> Unit,
    onPrivacyPolicy: () -> Unit,
    onTerms: () -> Unit,
    onDeleteAccount: () -> Unit,
    onLogOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var sheet by rememberSaveable { mutableStateOf(ProfileSheet.None) }
    val spacing = SetryTheme.spacing
    val c = SetryTheme.colors
    val character = SetryCharacter.forPerson(profile.characterKey, profile.ownerAccountId.value)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.space20, vertical = spacing.space12),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.space12),
    ) {
        SetryCharacterAvatar(character, size = 96.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                profile.displayName,
                style = SetryTheme.typography.headingL,
                color = c.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                email ?: "@${profile.username.value}",
                style = SetryTheme.typography.bodyM,
                color = c.textSecondary,
            )
            if (offline) {
                Text(
                    stringResource(R.string.account_profile_offline),
                    style = SetryTheme.typography.caption,
                    color = c.warning,
                )
            }
        }
        SetryButton(
            text = stringResource(R.string.profile_change_character),
            onClick = { sheet = ProfileSheet.Character },
            style = SetryButtonStyle.Secondary,
            size = SetryButtonSize.M,
            enabled = !busy && !offline,
        )
        SetryProBanner(
            title = stringResource(R.string.profile_pro_title),
            detail = stringResource(R.string.profile_pro_detail),
            onClick = onPro,
            modifier = Modifier.padding(top = spacing.space8),
        )
        SetrySurfaceCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = spacing.space16, vertical = spacing.space4)) {
                SetrySettingRow(
                    icon = SetryIcon.Bell,
                    label = stringResource(R.string.profile_notifications),
                    trailing = {
                        SetrySwitch(checked = settings.notificationsEnabled, onCheckedChange = onNotifications)
                    },
                )
                SetrySettingRow(
                    icon = SetryIcon.Cash,
                    label = stringResource(R.string.profile_currency),
                    value = settings.currency,
                    onClick = { sheet = ProfileSheet.Currency },
                )
                SetrySettingRow(
                    icon = SetryIcon.Moon,
                    label = stringResource(R.string.profile_appearance),
                    value = stringResource(
                        if (settings.darkTheme) R.string.profile_appearance_dark else R.string.profile_appearance_light,
                    ),
                    onClick = { sheet = ProfileSheet.Appearance },
                )
                SetrySettingRow(
                    icon = SetryIcon.Shield,
                    label = stringResource(R.string.profile_privacy_security),
                    onClick = { sheet = ProfileSheet.Privacy },
                )
            }
        }
        SetryButton(
            text = stringResource(R.string.profile_log_out),
            onClick = onLogOut,
            style = SetryButtonStyle.Text,
            enabled = !busy,
            modifier = Modifier.padding(top = spacing.space8),
        )
    }

    CharacterSheet(
        visible = sheet == ProfileSheet.Character,
        current = character,
        saving = settings.savingCharacter,
        failed = settings.characterFailed,
        onPick = { picked -> onPickCharacter(picked.name.uppercase(Locale.ROOT)) { sheet = ProfileSheet.None } },
        onDismiss = { sheet = ProfileSheet.None },
    )
    CurrencySheet(
        visible = sheet == ProfileSheet.Currency,
        current = settings.currency,
        onPick = {
            onCurrency(it)
            sheet = ProfileSheet.None
        },
        onDismiss = { sheet = ProfileSheet.None },
    )
    AppearanceSheet(
        visible = sheet == ProfileSheet.Appearance,
        dark = settings.darkTheme,
        darkNeedsPro = settings.darkNeedsPro,
        onPick = { dark ->
            sheet = ProfileSheet.None
            onDarkTheme(dark)
        },
        onDismiss = { sheet = ProfileSheet.None },
    )
    SetryBottomSheet(
        visible = sheet == ProfileSheet.Privacy,
        onDismissRequest = { sheet = ProfileSheet.None },
        title = stringResource(R.string.profile_privacy_security),
        headerAction = { CloseButton { sheet = ProfileSheet.None } },
    ) {
        Text(
            stringResource(R.string.account_public_profile_explanation),
            style = SetryTheme.typography.bodySmall,
            color = c.textSecondary,
        )
        Column {
            listOf(
                R.string.account_edit_profile to onEditProfile,
                R.string.account_blocked_users to onBlockedUsers,
                R.string.account_privacy to onPrivacyPolicy,
                R.string.account_terms to onTerms,
            ).forEach { (label, action) ->
                SheetRow(stringResource(label)) {
                    sheet = ProfileSheet.None
                    action()
                }
            }
            SheetRow(stringResource(R.string.account_delete_account), danger = true) {
                sheet = ProfileSheet.None
                onDeleteAccount()
            }
        }
    }
}

private enum class ProfileSheet { None, Character, Currency, Appearance, Privacy }

/** Light or Dark (Phase 7f). Dark is a PRO benefit, marked with the PRO pill until bought. */
@Composable
private fun AppearanceSheet(
    visible: Boolean,
    dark: Boolean,
    darkNeedsPro: Boolean,
    onPick: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    SetryBottomSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.profile_appearance),
        headerAction = { CloseButton(onDismiss) },
    ) {
        Column {
            listOf(false, true).forEach { option ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable(role = Role.RadioButton) { onPick(option) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
                ) {
                    SetryRadio(selected = dark == option, onClick = null)
                    Text(
                        stringResource(if (option) R.string.profile_appearance_dark else R.string.profile_appearance_light),
                        style = SetryTheme.typography.bodyLStrong,
                        color = SetryTheme.colors.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    if (option && darkNeedsPro) {
                        SetryStatusPill(stringResource(R.string.profile_appearance_pro), SetryStatus.Pro)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CharacterSheet(
    visible: Boolean,
    current: SetryCharacter,
    saving: Boolean,
    failed: Boolean,
    onPick: (SetryCharacter) -> Unit,
    onDismiss: () -> Unit,
) {
    SetryBottomSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.profile_character_title),
        headerAction = { CloseButton(onDismiss) },
    ) {
        Text(
            stringResource(R.string.profile_character_body),
            style = SetryTheme.typography.bodySmall,
            color = SetryTheme.colors.textSecondary,
        )
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
            maxItemsInEachRow = 4,
        ) {
            SetryCharacter.entries.forEach { character ->
                SetryPersonPick(
                    name = character.name,
                    character = character,
                    selected = character == current,
                    onClick = { if (!saving && character != current) onPick(character) },
                )
            }
        }
        if (failed) {
            Text(
                stringResource(R.string.profile_character_failed),
                style = SetryTheme.typography.caption,
                color = SetryTheme.colors.error,
            )
        }
    }
}

@Composable
private fun CurrencySheet(
    visible: Boolean,
    current: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    SetryBottomSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.profile_currency),
        headerAction = { CloseButton(onDismiss) },
    ) {
        Text(
            stringResource(R.string.profile_currency_body),
            style = SetryTheme.typography.bodySmall,
            color = SetryTheme.colors.textSecondary,
        )
        Column(Modifier.verticalScroll(rememberScrollState())) {
            ProfileSettingsViewModel.currencyOptions(current).forEach { code ->
                val name = runCatching { Currency.getInstance(code).getDisplayName(Locale.getDefault()) }.getOrNull()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable(role = Role.Button) { onPick(code) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
                ) {
                    Text(code, style = SetryTheme.typography.bodyLStrong, color = SetryTheme.colors.textPrimary)
                    Text(
                        name.orEmpty(),
                        style = SetryTheme.typography.bodyM,
                        color = SetryTheme.colors.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    if (code == current) {
                        SetryIconImage(
                            SetryIcon.Check,
                            contentDescription = stringResource(R.string.profile_currency_selected),
                            modifier = Modifier.size(20.dp),
                            tint = SetryTheme.colors.actionPrimary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetRow(label: String, danger: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = SetryTheme.typography.bodyL,
            color = if (danger) SetryTheme.colors.error else SetryTheme.colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        SetryIconImage(
            SetryIcon.ChevronRight,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = SetryTheme.colors.textSecondary,
        )
    }
    HorizontalDivider(color = SetryTheme.colors.divider)
}

@Composable
private fun CloseButton(onClick: () -> Unit) = SetryIconButton(
    icon = SetryIcon.X,
    contentDescription = stringResource(R.string.profile_close),
    onClick = onClick,
    style = SetryIconButtonStyle.Subtle,
)
