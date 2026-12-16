package com.dps.setry.feature.home.impl

import com.dps.setry.domain.account.api.Account
import com.dps.setry.domain.account.api.AccountId
import com.dps.setry.domain.account.api.AccountSessionFailureReason
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.AccountState
import com.dps.setry.domain.account.api.AvatarState
import com.dps.setry.domain.account.api.Profile
import com.dps.setry.domain.account.api.ProfileAvatar
import com.dps.setry.domain.account.api.ProfileVersion
import com.dps.setry.domain.account.api.Username
import com.dps.setry.core.model.UserId
import com.dps.setry.domain.balance.api.BalanceFriend
import com.dps.setry.domain.balance.api.BalancesOverview
import com.dps.setry.domain.balance.api.ConvertedTotal
import com.dps.setry.domain.balance.api.CurrencyAmount
import com.dps.setry.domain.balance.api.FriendBalance
import com.dps.setry.domain.balance.api.OverallBalance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeUiStateTest {
    @Test
    fun `signed-in account greets by first name and keys the character by account id`() {
        val state = homeUiState(AccountSessionState.Ready(account("Olha Kovalenko")), activityUnreadCount = 3)

        assertEquals(HomeUiState(firstName = "Olha", characterKey = "acc-1", activityUnreadCount = 3), state)
    }

    @Test
    fun `offline account keeps the greeting and unread count`() {
        val state = homeUiState(AccountSessionState.Offline(account("  Jaime  ")), activityUnreadCount = 1)

        assertEquals("Jaime", state.firstName)
        assertEquals("acc-1", state.characterKey)
        assertEquals(1, state.activityUnreadCount)
    }

    @Test
    fun `account without a profile or with a blank name uses the anonymous greeting`() {
        assertNull(homeUiState(AccountSessionState.Ready(account(name = null)), 0).firstName)
        assertNull(homeUiState(AccountSessionState.Ready(account(name = "   ")), 0).firstName)
        assertEquals("acc-1", homeUiState(AccountSessionState.Ready(account(name = null)), 0).characterKey)
    }

    @Test
    fun `signed-out and unresolved sessions show the default Home with no badge`() {
        listOf(
            AccountSessionState.SignedOut,
            AccountSessionState.GoogleOnly,
            AccountSessionState.Resolving,
            AccountSessionState.ActivationRequired,
            AccountSessionState.Failed(AccountSessionFailureReason.Network),
        ).forEach { session ->
            assertEquals(HomeUiState(), homeUiState(session, activityUnreadCount = 5))
        }
    }

    @Test
    fun `negative unread count never reaches the badge`() {
        assertEquals(0, homeUiState(AccountSessionState.Ready(account("Olha")), -2).activityUnreadCount)
    }

    @Test
    fun `numbers appear only with friends and a known overall total`() {
        val session = AccountSessionState.Ready(account("Olha"))
        val overall = OverallBalance("USD", owedToYouMinor = 11050, youOweMinor = 3600, approximate = false)
        val friend = FriendBalance(
            friend = BalanceFriend(UserId("f-1"), "Jaime Torphy", "jaime", avatarAvailable = false),
            lastExpenseTitle = "Taxi from airport",
            balances = listOf(CurrencyAmount("USD", -2400)),
            total = ConvertedTotal("USD", -2400, approximate = false),
        )

        val ready = homeUiState(session, 0, BalancesOverview("USD", null, listOf(friend), overall)) { it }
        assertEquals(7450L, ready.balances?.netMinor)
        assertEquals(listOf(friend), ready.balances?.settleNext)

        // No friends yet, or a missing exchange rate: first-open Home, never a guessed number.
        assertNull(homeUiState(session, 0, BalancesOverview("USD", null, emptyList(), overall)).balances)
        assertNull(homeUiState(session, 0, BalancesOverview("USD", null, listOf(friend), null)).balances)
        assertNull(homeUiState(session, 0, null).balances)
    }

    private fun account(name: String?) = Account(
        id = AccountId("acc-1"),
        state = AccountState.Active,
        profile = name?.let {
            Profile(
                ownerAccountId = AccountId("acc-1"),
                username = requireNotNull(Username.parse("olha")),
                displayName = it,
                version = ProfileVersion(1),
                avatar = ProfileAvatar(state = AvatarState.None, available = false, revision = 0),
                updatedAt = "2026-12-15T00:00:00Z",
            )
        },
    )
}
