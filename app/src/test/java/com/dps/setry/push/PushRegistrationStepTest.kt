package com.dps.setry.push

import com.dps.setry.domain.account.api.Account
import com.dps.setry.domain.account.api.AccountId
import com.dps.setry.domain.account.api.AccountSessionFailureReason
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.AccountState
import org.junit.Assert.assertEquals
import org.junit.Test

class PushRegistrationStepTest {
    private val account = Account(id = AccountId("acc-1"), state = AccountState.Active, profile = null)

    @Test
    fun `a ready account registers the device`() {
        assertEquals(PushRegistrationStep.Register("acc-1"), pushRegistrationStep(AccountSessionState.Ready(account)))
    }

    @Test
    fun `signing out or deleting the account stops notifications`() {
        listOf(
            AccountSessionState.SignedOut,
            AccountSessionState.GoogleOnly,
            AccountSessionState.DeletionPending(AccountId("acc-1"), null),
        ).forEach { assertEquals(PushRegistrationStep.Unregister, pushRegistrationStep(it)) }
    }

    @Test
    fun `offline, resolving and failures keep the current registration`() {
        listOf(
            AccountSessionState.Offline(account),
            AccountSessionState.Resolving,
            AccountSessionState.ActivationRequired,
            AccountSessionState.Failed(AccountSessionFailureReason.Network),
        ).forEach { assertEquals(PushRegistrationStep.Wait, pushRegistrationStep(it)) }
    }
}
