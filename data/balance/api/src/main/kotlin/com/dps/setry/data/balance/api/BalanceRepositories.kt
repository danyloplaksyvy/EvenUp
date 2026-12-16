package com.dps.setry.data.balance.api

import com.dps.setry.core.model.UserId
import com.dps.setry.domain.balance.api.BalanceResult
import com.dps.setry.domain.balance.api.BalancesOverview
import com.dps.setry.domain.balance.api.ContactMatch
import com.dps.setry.domain.balance.api.FriendLedger
import com.dps.setry.domain.balance.api.LedgerEntry
import com.dps.setry.domain.balance.api.PaymentAction
import com.dps.setry.domain.balance.api.RecordPaymentCommand
import kotlinx.coroutines.flow.Flow

/** Balances and payments with Setry friends. No money moves through Setry. */
interface BalanceRepository {
    /** The last loaded overview for [owner], or null before the first refresh. */
    fun observeOverview(owner: UserId): Flow<BalancesOverview?>

    suspend fun refresh(owner: UserId, displayCurrency: String): BalanceResult<BalancesOverview>

    suspend fun ledger(owner: UserId, friend: UserId, displayCurrency: String): BalanceResult<FriendLedger>

    suspend fun recordPayment(owner: UserId, command: RecordPaymentCommand): BalanceResult<LedgerEntry.Payment>

    suspend fun changePayment(owner: UserId, paymentId: String, action: PaymentAction): BalanceResult<LedgerEntry.Payment>

    /** Drops cached balances, for sign-out and account switches. */
    fun clear()
}

/** Opt-in matching of contacts with Setry accounts. Contact details never leave the device unhashed. */
interface ContactDiscoveryRepository {
    suspend fun isDiscoverable(): BalanceResult<Boolean>

    suspend fun setDiscoverable(enabled: Boolean): BalanceResult<Boolean>

    /** [emailHashes]: SHA-256 hex of each trimmed, lowercased email, computed on the device. */
    suspend fun match(emailHashes: List<String>): BalanceResult<List<ContactMatch>>
}

/** Reads email addresses from the device's contacts; needs the contacts permission. */
interface DeviceContactsReader {
    /** Raw addresses as stored; empty when the permission is missing or there are none. */
    suspend fun emails(): List<String>
}
