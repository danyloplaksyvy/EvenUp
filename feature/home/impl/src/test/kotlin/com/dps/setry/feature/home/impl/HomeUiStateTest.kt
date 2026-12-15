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
