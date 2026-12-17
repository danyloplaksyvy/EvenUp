package com.dps.setry.domain.balance.api

/** Friends list chips (Figma ui v2 › 19): All, Owe you, You owe, Settled. */
enum class BalanceFilter { All, OweYou, YouOwe, Settled }

/** Which way a friend's balance points overall. */
enum class BalanceDirection { OwesYou, YouOwe, Settled, Mixed }

interface FilterFriendBalancesUseCase {
    /** Applies the chip and a case-insensitive name or username search, keeping the order given. */
    operator fun invoke(friends: List<FriendBalance>, filter: BalanceFilter, query: String): List<FriendBalance>

    fun direction(friend: FriendBalance): BalanceDirection

    /**
     * Home's "Settle up next" (Figma ui v2 › 09): friends with an open balance, largest converted
     * total first. Friends whose total can't be converted follow in the order given.
     */
    fun settleUpNext(friends: List<FriendBalance>, limit: Int = 3): List<FriendBalance>
}

/**
 * The currency totals are shown in: the user's saved default when it is a real currency, else the
 * locale's, else USD.
 */
fun resolveDisplayCurrency(saved: String?, locale: java.util.Locale): String {
    fun valid(code: String?) = code?.takeIf { runCatching { java.util.Currency.getInstance(it) }.isSuccess }
    return valid(saved)
        ?: valid(runCatching { java.util.Currency.getInstance(locale).currencyCode }.getOrNull())?.takeUnless { it == "XXX" }
        ?: "USD"
}

/** Friend detail sections (Figma ui v2 › 20, 23). */
data class LedgerSections(
    /** What makes up the current balance: entries since it was last zero, newest first. */
    val whatItsFor: List<LedgerEntry>,
    /** Everything before that, newest first. */
    val earlier: List<LedgerEntry>,
)

interface SplitLedgerUseCase {
    /**
     * Splits [entries] (newest first) at the last moment the balance was zero, working back from
     * the current [balances], so a ledger shortened by paging still splits correctly.
     */
    operator fun invoke(entries: List<LedgerEntry>, balances: List<CurrencyAmount>): LedgerSections
}

/** One currency the user can settle, and the most they can record in it. */
data class SettleOption(
    val currency: String,
    val direction: PaymentDirection,
    val maxMinor: Long,
)

enum class SettleAmountError { NotPositive, MoreThanOwed }

interface SettleUpUseCase {
    /**
     * What can be settled with a friend: for each currency with a balance, paying them (you owe)
     * or marking as paid (they owe you). Ordered by [preferredCurrency] first, then largest amount.
     */
    fun options(balances: List<CurrencyAmount>, preferredCurrency: String?): List<SettleOption>

    /** Null when [amountMinor] can be recorded for [option]. */
    fun validate(option: SettleOption, amountMinor: Long): SettleAmountError?
}

/**
 * The form a contact's email takes before it leaves the device: trimmed, lowercased, then
 * SHA-256 as lowercase hex. Must match the Worker's `emailHash`. Returns null for text that is
 * not an email address, so it is never sent.
 */
fun contactEmailHash(email: String): String? {
    val normalized = email.trim().lowercase(java.util.Locale.ROOT)
    val at = normalized.indexOf('@')
    if (at <= 0 || at == normalized.lastIndex || normalized.any { it.isWhitespace() }) return null
    val digest = java.security.MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { byte -> "%02x".format(byte) }
}
