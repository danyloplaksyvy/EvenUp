package com.dps.setry.domain.group.impl

import com.dps.setry.core.model.UserId
import com.dps.setry.domain.balance.api.ConvertedTotal
import com.dps.setry.domain.balance.api.CurrencyAmount
import com.dps.setry.domain.group.api.GroupDetail
import com.dps.setry.domain.group.api.GroupId
import com.dps.setry.domain.group.api.GroupKind
import com.dps.setry.domain.group.api.GroupNameError
import com.dps.setry.domain.group.api.GroupStanding
import com.dps.setry.domain.group.api.GroupSummary
import com.dps.setry.domain.group.api.GroupsOverall
import com.dps.setry.domain.group.api.GroupsOverview
import com.dps.setry.domain.group.api.MemberBalance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultGroupRulesTest {
    private val rules = DefaultGroupRules()

    @Test
    fun `a group name is trimmed and must be 1 to 60 characters`() {
        assertEquals("Trip to Paris" to null, rules.validateName("  Trip to Paris "))
        assertEquals(null to GroupNameError.Blank, rules.validateName("   "))
        assertEquals(null to GroupNameError.TooLong, rules.validateName("x".repeat(61)))
        assertEquals("x".repeat(60) to null, rules.validateName("x".repeat(60)))
    }

    @Test
    fun `standing says get back, you owe, or all square from the converted total`() {
        val usd = { minor: Long -> ConvertedTotal("USD", minor, false) }
        assertEquals(
            GroupStanding.GetBack(usd(8650)),
            rules.standing(listOf(CurrencyAmount("USD", 8650)), usd(8650)),
        )
        // You owe is shown as a positive amount.
        assertEquals(
            GroupStanding.YouOwe(usd(1200)),
            rules.standing(listOf(CurrencyAmount("USD", -1200)), usd(-1200)),
        )
        assertEquals(GroupStanding.AllSquare, rules.standing(emptyList(), usd(0)))
        assertEquals(GroupStanding.AllSquare, rules.standing(listOf(CurrencyAmount("USD", 0)), null))
    }

    @Test
    fun `without a rate, or when currencies cancel out, balances show per currency`() {
        val open = listOf(CurrencyAmount("EUR", 500), CurrencyAmount("USD", -585))
        assertEquals(GroupStanding.Unconverted(open), rules.standing(open, null))
        assertEquals(GroupStanding.Unconverted(open), rules.standing(open, ConvertedTotal("USD", 0, true)))
    }

    @Test
    fun `overall standing nets what you get back against what you owe`() {
        fun overview(owed: Long, owe: Long) = GroupsOverview("USD", emptyList(), GroupsOverall("USD", owed, owe, false))
        assertEquals(GroupStanding.GetBack(ConvertedTotal("USD", 7450, false)), rules.overallStanding(overview(8650, 1200)))
        assertEquals(GroupStanding.YouOwe(ConvertedTotal("USD", 300, false)), rules.overallStanding(overview(900, 1200)))
        assertEquals(GroupStanding.AllSquare, rules.overallStanding(overview(0, 0)))
    }

    @Test
    fun `overall without a rate sums each currency across groups`() {
        val overview = GroupsOverview(
            "USD",
            listOf(
                summary("a", listOf(CurrencyAmount("EUR", 500), CurrencyAmount("GBP", 100))),
                summary("b", listOf(CurrencyAmount("EUR", -200))),
                summary("c", emptyList()),
            ),
            overall = null,
        )
        assertEquals(
            GroupStanding.Unconverted(listOf(CurrencyAmount("EUR", 300), CurrencyAmount("GBP", 100))),
            rules.overallStanding(overview),
        )
        assertEquals(GroupStanding.AllSquare, rules.overallStanding(overview.copy(groups = emptyList())))
    }

    @Test
    fun `your balances list people who owe you first, then people you owe, largest first`() {
        val ordered = rules.orderMemberBalances(
            listOf(
                member("jaime", -2400),
                member("adrienne", 4850),
                member("ervin", 0),
                member("maryann", 6200),
                member("sophia", -100),
            ),
        )
        assertEquals(listOf("maryann", "adrienne", "jaime", "sophia"), ordered.map { it.userId.value })
    }

    @Test
    fun `you can leave only when you are square with everyone in the group`() {
        val square = detail(yourBalances = emptyList(), withMembers = emptyList())
        assertTrue(rules.canLeave(square))
        assertFalse(rules.canLeave(square.copy(yourBalances = listOf(CurrencyAmount("EUR", 100)))))
        // Owed by one member and owing another nets to zero, but both are still open.
        assertFalse(rules.canLeave(square.copy(withMembers = listOf(member("a", 100), member("b", -100)))))
    }

    @Test
    fun `the last used group is preselected only while you are still in it`() {
        val groups = listOf(summary("trip", emptyList()), summary("flat", emptyList()))
        assertEquals(GroupId("flat"), rules.preselectGroup(GroupId("flat"), groups)?.id)
        assertNull(rules.preselectGroup(GroupId("left"), groups))
        assertNull(rules.preselectGroup(null, groups))
    }

    private fun summary(id: String, balances: List<CurrencyAmount>) =
        GroupSummary(GroupId(id), id, GroupKind.Trip, 2, 0, balances, null)

    private fun member(id: String, minor: Long) = MemberBalance(
        userId = UserId(id),
        displayName = id,
        balances = if (minor == 0L) emptyList() else listOf(CurrencyAmount("USD", minor)),
        total = ConvertedTotal("USD", minor, false),
    )

    private fun detail(yourBalances: List<CurrencyAmount>, withMembers: List<MemberBalance>) = GroupDetail(
        id = GroupId("g"),
        name = "Trip",
        kind = GroupKind.Trip,
        displayCurrency = "USD",
        members = emptyList(),
        spent = emptyList(),
        yourBalances = yourBalances,
        yourTotal = null,
        withMembers = withMembers,
        betweenOthers = emptyList(),
        expenses = emptyList(),
    )
}
