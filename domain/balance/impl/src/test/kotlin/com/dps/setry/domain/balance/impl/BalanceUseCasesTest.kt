package com.dps.setry.domain.balance.impl

import com.dps.setry.core.model.UserId
import com.dps.setry.domain.balance.api.BalanceDirection
import com.dps.setry.domain.balance.api.BalanceFilter
import com.dps.setry.domain.balance.api.BalanceFriend
import com.dps.setry.domain.balance.api.ConvertedTotal
import com.dps.setry.domain.balance.api.CurrencyAmount
import com.dps.setry.domain.balance.api.FriendBalance
import com.dps.setry.domain.balance.api.LedgerEntry
import com.dps.setry.domain.balance.api.PaymentDirection
import com.dps.setry.domain.balance.api.PaymentMethod
import com.dps.setry.domain.balance.api.PaymentStatus
import com.dps.setry.domain.balance.api.SettleAmountError
import com.dps.setry.domain.balance.api.SettleOption
import com.dps.setry.domain.balance.api.contactEmailHash
import com.dps.setry.domain.balance.api.resolveDisplayCurrency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BalanceUseCasesTest {
    private val filter = DefaultFilterFriendBalancesUseCase()
    private val split = DefaultSplitLedgerUseCase()
    private val settle = DefaultSettleUpUseCase()

    private val maryann = friend("Maryann Marquardt", "maryann", CurrencyAmount("USD", 6200))
    private val jaime = friend("Jaime Torphy", "jaime", CurrencyAmount("USD", -2400))
    private val ervin = friend("Ervin Rippin", "ervin")
    private val mixedOwed = friend("Sophia", "sophia", CurrencyAmount("USD", 1000), CurrencyAmount("EUR", -500), total = 450)
    private val mixedUnknown = friend("Nova", "nova", CurrencyAmount("USD", 1000), CurrencyAmount("EUR", -500))
    private val everyone = listOf(maryann, jaime, ervin, mixedOwed, mixedUnknown)

    @Test
    fun `chips sort friends by who owes whom`() {
        assertEquals(everyone, filter(everyone, BalanceFilter.All, ""))
        assertEquals(listOf(maryann, mixedOwed), filter(everyone, BalanceFilter.OweYou, ""))
        assertEquals(listOf(jaime), filter(everyone, BalanceFilter.YouOwe, ""))
        assertEquals(listOf(ervin), filter(everyone, BalanceFilter.Settled, ""))
        assertEquals(BalanceDirection.Mixed, filter.direction(mixedUnknown))
    }

    @Test
    fun `settle up next skips settled friends and puts the largest converted total first`() {
        val withTotals = listOf(
            jaime.copy(total = ConvertedTotal("USD", -2400, approximate = false)),
            ervin,
            mixedUnknown,
            maryann.copy(total = ConvertedTotal("USD", 6200, approximate = false)),
        )

        assertEquals(
            listOf("maryann", "jaime", "nova"),
            filter.settleUpNext(withTotals).map { it.friend.username },
        )
        assertEquals(listOf("maryann"), filter.settleUpNext(withTotals, limit = 1).map { it.friend.username })
    }

    @Test
    fun `display currency falls back from the saved code to the locale to USD`() {
        assertEquals("EUR", resolveDisplayCurrency("EUR", java.util.Locale.US))
        assertEquals("USD", resolveDisplayCurrency("NOPE", java.util.Locale.US))
        assertEquals("GBP", resolveDisplayCurrency(null, java.util.Locale.UK))
        assertEquals("USD", resolveDisplayCurrency(null, java.util.Locale.ROOT))
    }

    @Test
    fun `contact emails are normalized and hashed like the Worker, and non-emails are dropped`() {
        // sha256("alice@example.com")
        val expected = "ff8d9819fc0e12bf0d24892e45987e249a28dce836a85cad60e28eaaa8c6d976"
        assertEquals(expected, contactEmailHash("alice@example.com"))
        assertEquals(expected, contactEmailHash("  Alice@Example.COM "))
        assertNull(contactEmailHash("not an email"))
        assertNull(contactEmailHash("@example.com"))
        assertNull(contactEmailHash("alice@"))
    }

    @Test
    fun `search matches names and usernames, with or without @`() {
        assertEquals(listOf(jaime), filter(everyone, BalanceFilter.All, "torph"))
        assertEquals(listOf(maryann), filter(everyone, BalanceFilter.All, "@MARYANN"))
        assertEquals(emptyList<FriendBalance>(), filter(everyone, BalanceFilter.OweYou, "jaime"))
    }

    @Test
    fun `ledger splits at the last time the balance was zero`() {
        // Oldest to newest: dinner +4000, they paid 4000 (zero), taxi +2400, undone payment.
        val dinner = expense("dinner", 1, 4000)
        val settled = payment("p1", 2, PaymentDirection.TheyPaid, 4000)
        val taxi = expense("taxi", 3, 2400)
        val undone = payment("p2", 4, PaymentDirection.TheyPaid, 2400, PaymentStatus.Undone)
        val entries = listOf(undone, taxi, settled, dinner)

        val sections = split(entries, listOf(CurrencyAmount("USD", 2400)))

        assertEquals(listOf(undone, taxi), sections.whatItsFor)
        assertEquals(listOf(settled, dinner), sections.earlier)
    }

    @Test
    fun `a settled friend has nothing in what it's for`() {
        val entries = listOf(payment("p1", 2, PaymentDirection.YouPaid, 1500), expense("lunch", 1, -1500))

        val sections = split(entries, emptyList())

        assertEquals(emptyList<LedgerEntry>(), sections.whatItsFor)
        assertEquals(entries, sections.earlier)
    }

    @Test
    fun `a balance never zero in the loaded history keeps every entry in what it's for`() {
        val entries = listOf(expense("taxi", 2, 2400), expense("dinner", 1, 1000))

        assertEquals(entries, split(entries, listOf(CurrencyAmount("USD", 9400))).whatItsFor)
    }

    @Test
    fun `each currency is split on its own`() {
        val euroLunch = expense("lunch", 1, 1000, currency = "EUR")
        val usdTaxi = expense("taxi", 2, 2400)
        val euroPaid = payment("p1", 3, PaymentDirection.TheyPaid, 1000, currency = "EUR")
        val entries = listOf(euroPaid, usdTaxi, euroLunch)

        // USD 24.00 is still owed, so nothing is "earlier" yet.
        val sections = split(entries, listOf(CurrencyAmount("USD", 2400)))

        assertEquals(entries, sections.whatItsFor)
    }

    @Test
    fun `settle options point the right way and prefer the user's currency`() {
        val options = settle.options(
            listOf(CurrencyAmount("EUR", 900), CurrencyAmount("USD", -2400), CurrencyAmount("UAH", 0)),
            preferredCurrency = "EUR",
        )

        assertEquals(
            listOf(
                SettleOption("EUR", PaymentDirection.TheyPaid, 900),
                SettleOption("USD", PaymentDirection.YouPaid, 2400),
            ),
            options,
        )
    }

    @Test
    fun `settle amounts must be positive and not more than owed`() {
        val option = SettleOption("USD", PaymentDirection.YouPaid, 2400)

        assertNull(settle.validate(option, 2400))
        assertNull(settle.validate(option, 1))
        assertEquals(SettleAmountError.MoreThanOwed, settle.validate(option, 2401))
        assertEquals(SettleAmountError.NotPositive, settle.validate(option, 0))
    }

    private fun friend(name: String, username: String, vararg balances: CurrencyAmount, total: Long? = null) = FriendBalance(
        friend = BalanceFriend(UserId(username), name, username, avatarAvailable = false),
        lastExpenseTitle = null,
        balances = balances.toList(),
        total = total?.let { ConvertedTotal("USD", it, approximate = true) },
    )

    private fun expense(id: String, at: Long, amount: Long, currency: String = "USD") =
        LedgerEntry.Expense(id, at, currency, title = id, date = null, amountMinor = amount)

    private fun payment(
        id: String,
        at: Long,
        direction: PaymentDirection,
        amount: Long,
        status: PaymentStatus = PaymentStatus.Recorded,
        currency: String = "USD",
    ) = LedgerEntry.Payment(id, at, currency, direction, recordedByYou = true, amountMinor = amount, method = PaymentMethod.Cash, status = status)
}
