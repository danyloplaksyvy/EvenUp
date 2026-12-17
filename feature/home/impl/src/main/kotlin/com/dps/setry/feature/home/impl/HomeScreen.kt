package com.dps.setry.feature.home.impl

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.AnnotatedString
import com.dps.setry.core.designsystem.api.forUser
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import com.dps.setry.core.designsystem.api.SetryAvatarSize
import com.dps.setry.core.designsystem.api.SetryCharacter
import com.dps.setry.core.designsystem.api.SetryCharacterAvatar
import com.dps.setry.core.designsystem.api.SetryEmptyState
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryIconButton
import com.dps.setry.core.designsystem.api.SetryIconButtonStyle
import com.dps.setry.core.designsystem.api.SetryIconImage
import com.dps.setry.core.designsystem.api.SetryIconSize
import com.dps.setry.core.designsystem.api.SetryAmountTrailing
import com.dps.setry.core.designsystem.api.SetryMoneyTone
import com.dps.setry.core.designsystem.api.SetryPersonRow
import com.dps.setry.core.designsystem.api.SetrySceneImage
import com.dps.setry.core.designsystem.api.SetrySurfaceCard
import com.dps.setry.core.designsystem.api.SetryTextButton
import com.dps.setry.core.designsystem.api.color
import com.dps.setry.core.model.UserId
import com.dps.setry.domain.balance.api.BalanceFriend
import com.dps.setry.domain.balance.api.ConvertedTotal
import com.dps.setry.domain.balance.api.CurrencyAmount
import com.dps.setry.domain.balance.api.FriendBalance
import com.dps.setry.domain.balance.api.OverallBalance
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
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
    onCreateGroup: () -> Unit = {},
    onFriend: (String) -> Unit = {},
    onSeeAllFriends: () -> Unit = {},
) {
    SetryLightStatusBarIcons()
    val balances = state.balances
    if (balances == null) {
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
                actionLabel = stringResource(R.string.home_create_group),
                onAction = onCreateGroup,
                actionIcon = SetryIcon.Plus,
                secondaryLabel = stringResource(R.string.home_add_expense),
                onSecondary = onAddExpense,
                modifier = Modifier.weight(1f),
            )
        }
        return
    }
    val spacing = SetryTheme.spacing
    Column(
        Modifier
            .fillMaxSize()
            .background(SetryTheme.colors.bgCanvas)
            .verticalScroll(rememberScrollState()),
    ) {
        Column(Modifier.fillMaxWidth().background(SetryTheme.colors.bgBrand)) {
            HomeHeader(state, onProfile, onActivity, bottomPadding = spacing.space8)
            OverallHeadline(balances)
            SetrySceneImage(
                scene = SetryScene.GroupHug,
                modifier = Modifier.fillMaxWidth().padding(top = spacing.space16),
                contentScale = ContentScale.FillWidth,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(spacing.space20),
            horizontalArrangement = Arrangement.spacedBy(spacing.space12),
        ) {
            TotalTile(
                label = stringResource(R.string.home_you_get_back),
                amount = balances.overall.money(balances.overall.owedToYouMinor, SetryTheme.typography.bodyM),
                icon = SetryIcon.ArrowIn,
                tone = SetryMoneyTone.Owed,
                modifier = Modifier.weight(1f),
            )
            TotalTile(
                label = stringResource(R.string.home_you_owe),
                amount = balances.overall.money(balances.overall.youOweMinor, SetryTheme.typography.bodyM),
                icon = SetryIcon.ArrowOut,
                tone = SetryMoneyTone.Owe,
                modifier = Modifier.weight(1f),
            )
        }
        if (balances.settleNext.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = spacing.space20, end = spacing.space8),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.home_settle_next),
                    style = SetryTheme.typography.headingM,
                    color = SetryTheme.colors.textPrimary,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                SetryTextButton(stringResource(R.string.home_see_all), onSeeAllFriends)
            }
            SetrySurfaceCard(
                modifier = Modifier.fillMaxWidth().padding(
                    start = spacing.space20,
                    end = spacing.space20,
                    top = spacing.space8,
                    bottom = spacing.space24,
                ),
            ) {
                Column(Modifier.padding(vertical = spacing.space8)) {
                    balances.settleNext.forEach { friend ->
                        SettleNextRow(friend, onClick = { onFriend(friend.friend.userId.value) })
                    }
                }
            }
        }
    }
}

@Composable
private fun OverallHeadline(balances: HomeBalances) {
    val spacing = SetryTheme.spacing
    val net = balances.netMinor
    Column(Modifier.padding(horizontal = spacing.space20)) {
        Text(
            text = stringResource(
                when {
                    net > 0 -> R.string.home_overall_get_back
                    net < 0 -> R.string.home_overall_owe
                    else -> R.string.home_overall_square
                },
            ),
            style = SetryTheme.typography.bodyLStrong,
            color = SetryTheme.colors.textPrimary,
        )
        Text(
            text = balances.overall.money(kotlin.math.abs(net), SetryTheme.typography.headingM),
            style = SetryTheme.typography.displayAmount,
            color = SetryTheme.colors.textInverse,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TotalTile(
    label: String,
    amount: AnnotatedString,
    icon: SetryIcon,
    tone: SetryMoneyTone,
    modifier: Modifier = Modifier,
) {
    val spacing = SetryTheme.spacing
    SetrySurfaceCard(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(spacing.space16),
            verticalArrangement = Arrangement.spacedBy(spacing.space8),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.space8),
            ) {
                SetryIconImage(icon = icon, contentDescription = null, modifier = Modifier.size(SetryIconSize.M), tint = tone.color())
                Text(label, style = SetryTheme.typography.bodyM, color = SetryTheme.colors.textSecondary, maxLines = 1)
            }
            Text(
                amount,
                style = SetryTheme.typography.headingL,
                color = tone.color(),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SettleNextRow(friend: FriendBalance, onClick: () -> Unit) {
    val total = friend.total
    val single = friend.balances.singleOrNull()
    val signed = total?.amountMinor ?: single?.amountMinor
    SetryPersonRow(
        name = friend.friend.displayName,
        character = SetryCharacter.forUser(friend.friend.userId.value),
        detail = friend.lastExpenseTitle ?: "@${friend.friend.username}",
        onClick = onClick,
        trailing = {
            if (signed == null || signed == 0L) {
                Text(
                    stringResource(R.string.home_mixed),
                    style = SetryTheme.typography.bodyM,
                    color = SetryTheme.colors.textSecondary,
                )
            } else {
                val money = if (total != null) {
                    formatMoney(kotlin.math.abs(total.amountMinor), total.currency)
                        .let { if (total.approximate) stringResource(R.string.home_approximate, it) else it }
                } else {
                    formatMoney(kotlin.math.abs(single!!.amountMinor), single.currency)
                }
                SetryAmountTrailing(
                    caption = stringResource(if (signed > 0) R.string.home_owes_you else R.string.home_you_owe_short),
                    amount = money,
                    tone = if (signed > 0) SetryMoneyTone.Owed else SetryMoneyTone.Owe,
                )
            }
        },
    )
}

/**
 * The amount, with "about" in front when it was converted at a daily rate. "about" is drawn in
 * [qualifierStyle] (smaller than the amount) and never wraps away from the number.
 */
@Composable
private fun OverallBalance.money(minor: Long, qualifierStyle: TextStyle): AnnotatedString {
    val value = formatMoney(minor, currency)
    // Nothing is converted in a zero, so it is exact.
    if (!approximate || minor == 0L) return AnnotatedString(value)
    val template = stringResource(R.string.home_approximate, VALUE_MARK).replace(' ', NO_BREAK_SPACE)
    val at = template.indexOf(VALUE_MARK)
    val qualifier = qualifierStyle.toSpanStyle()
    return buildAnnotatedString {
        withStyle(qualifier) { append(template.substring(0, at)) }
        append(value)
        withStyle(qualifier) { append(template.substring(at + VALUE_MARK.length)) }
    }
}

private const val VALUE_MARK = "\u0000"
private const val NO_BREAK_SPACE = '\u00A0'

internal fun formatMoney(minor: Long, currency: String, locale: Locale = Locale.getDefault()): String {
    val digits = runCatching { Currency.getInstance(currency).defaultFractionDigits }.getOrNull()?.takeIf { it >= 0 } ?: 2
    val format = NumberFormat.getCurrencyInstance(locale).apply {
        runCatching { this.currency = Currency.getInstance(currency) }
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }
    return format.format(BigDecimal.valueOf(minor, digits))
}

@Composable
private fun HomeHeader(
    state: HomeUiState,
    onProfile: () -> Unit,
    onActivity: () -> Unit,
    bottomPadding: Dp = SetryTheme.spacing.space24,
) {
    val spacing = SetryTheme.spacing
    val character = state.characterKey?.let { SetryCharacter.forPerson(state.pickedCharacter, it) } ?: DefaultCharacter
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
                bottom = bottomPadding,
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

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun HomeBalancesPreview() {
    SetryTheme {
        HomeScreen(
            state = HomeUiState(
                firstName = "Olha",
                balances = HomeBalances(
                    overall = OverallBalance("USD", owedToYouMinor = 11050, youOweMinor = 3600, approximate = false),
                    settleNext = listOf(
                        FriendBalance(
                            friend = BalanceFriend(UserId("f-1"), "Jaime Torphy", "jaime", avatarAvailable = false),
                            lastExpenseTitle = "Taxi from airport",
                            balances = listOf(CurrencyAmount("USD", -2400)),
                            total = ConvertedTotal("USD", -2400, approximate = false),
                        ),
                    ),
                ),
            ),
            onProfile = {},
            onActivity = {},
            onAddExpense = {},
        )
    }
}
