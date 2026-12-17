package com.dps.setry.domain.activity.impl

import com.dps.setry.core.model.UserId
import com.dps.setry.domain.activity.api.ActivityActor
import com.dps.setry.domain.activity.api.ActivityEvent
import com.dps.setry.domain.activity.api.ActivityEventId
import com.dps.setry.domain.activity.api.ActivityEventType
import com.dps.setry.domain.activity.api.ActivityExpenseInvolvement
import com.dps.setry.domain.activity.api.ActivityExpenseRole
import com.dps.setry.domain.activity.api.ActivityFilter
import com.dps.setry.domain.activity.api.ActivityPayment
import com.dps.setry.domain.activity.api.ActivityPaymentStatus
import com.dps.setry.domain.activity.api.ActivityPeriod
import com.dps.setry.domain.activity.api.ActivityQuickFilter
import com.dps.setry.domain.activity.api.ActivityTarget
import com.dps.setry.domain.activity.api.ExpenseCategory
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class DefaultActivityRulesTest {
    private val rules = DefaultActivityRules()
    private val zone: ZoneId = ZoneOffset.UTC
    private val today: LocalDate = LocalDate.of(2026, 12, 17)

    private val jaime = ActivityActor(UserId("jaime"), "Jaime", false)
    private val sophia = ActivityActor(UserId("sophia"), "Sophia", false)

    private fun atDay(day: LocalDate, hour: Int = 12): Long =
        day.atStartOfDay(zone).plusHours(hour.toLong()).toInstant().toEpochMilli()

    private fun expense(
        id: String,
        title: String,
        role: ActivityExpenseRole,
        paidByYou: Boolean,
        actor: ActivityActor = jaime,
        day: LocalDate = today,
    ) = ActivityEvent(
        id = ActivityEventId(id),
        type = ActivityEventType.EXPENSE_CREATED,
        actor = actor,
        target = ActivityTarget.Expense(id),
        occurredAtEpochMillis = atDay(day),
        expenseTitle = title,
        expenseAmountMinor = 2_400,
        expenseCurrency = "USD",
        expenseInvolvement = ActivityExpenseInvolvement(paidByYou, if (paidByYou) "You" else actor.displayName, role, 1_200),
    )

    private fun payment(id: String, youPaid: Boolean, status: ActivityPaymentStatus, day: LocalDate = today) = ActivityEvent(
        id = ActivityEventId(id),
        type = ActivityEventType.PAYMENT_RECORDED,
        actor = sophia,
        target = ActivityTarget.Payment(id, sophia.userId),
        occurredAtEpochMillis = atDay(day),
        payment = ActivityPayment(1_800, "USD", "CASH", status, youPaid = youPaid, recordedByYou = false),
    )

    private val taxi = expense("taxi", "Taxi from airport", ActivityExpenseRole.BORROWED, paidByYou = false)
    private val dinner = expense("dinner", "Dinner at Chez Nora", ActivityExpenseRole.LENT, paidByYou = true, actor = sophia, day = today.minusDays(1))
    private val louvre = expense("louvre", "Louvre tickets", ActivityExpenseRole.LENT, paidByYou = true, day = today.minusDays(10))
    private val theyPaid = payment("paid-you", youPaid = false, status = ActivityPaymentStatus.CONFIRMED)
    private val youPaid = payment("you-paid", youPaid = true, status = ActivityPaymentStatus.RECORDED, day = today.minusDays(40))
    private val undone = payment("undone", youPaid = true, status = ActivityPaymentStatus.UNDONE)
    private val all = listOf(taxi, dinner, louvre, theyPaid, youPaid, undone)

    private fun ids(quick: ActivityQuickFilter, filter: ActivityFilter = ActivityFilter()) =
        rules.filter(all, quick, filter, today, zone).map { it.id.value }

    @Test
    fun `the category comes from the first word that names one`() {
        assertEquals(ExpenseCategory.FOOD, rules.categoryFor("Dinner at Chez Nora"))
        assertEquals(ExpenseCategory.TRANSPORT, rules.categoryFor("Taxi from airport"))
        assertEquals(ExpenseCategory.TICKETS, rules.categoryFor("Louvre tickets"))
        assertEquals(ExpenseCategory.GROCERIES, rules.categoryFor("groceries"))
        assertEquals(ExpenseCategory.GIFTS, rules.categoryFor("Flowers for Helen"))
        assertEquals(ExpenseCategory.GIFTS, rules.categoryFor("Birthday dinner"))
        assertEquals(ExpenseCategory.FOOD, rules.categoryFor("CAFÉ, 2 coffees"))
        assertEquals(ExpenseCategory.OTHER, rules.categoryFor("Rent"))
        assertEquals(ExpenseCategory.OTHER, rules.categoryFor(""))
        // Whole words only: "bart" is not "bar".
        assertEquals(ExpenseCategory.OTHER, rules.categoryFor("Bart's thing"))
    }

    @Test
    fun `chips pick what you paid, what you owe and payments that still count`() {
        assertEquals(all.map { it.id.value }, ids(ActivityQuickFilter.ALL))
        assertEquals(listOf("dinner", "louvre", "you-paid"), ids(ActivityQuickFilter.YOU_PAID))
        assertEquals(listOf("taxi"), ids(ActivityQuickFilter.YOU_OWE))
        assertEquals(listOf("paid-you", "you-paid"), ids(ActivityQuickFilter.SETTLED))
    }

    @Test
    fun `when keeps today, the last seven days, the last thirty days or a range`() {
        fun period(period: ActivityPeriod) = ids(ActivityQuickFilter.ALL, ActivityFilter(period = period))
        assertEquals(listOf("taxi", "paid-you", "undone"), period(ActivityPeriod.Today))
        assertEquals(listOf("taxi", "dinner", "paid-you", "undone"), period(ActivityPeriod.Week))
        assertEquals(listOf("taxi", "dinner", "louvre", "paid-you", "undone"), period(ActivityPeriod.Month))
        assertEquals(
            listOf("dinner", "louvre"),
            period(ActivityPeriod.Range(today.minusDays(10), today.minusDays(1))),
        )
    }

    @Test
    fun `who and category narrow further, and category keeps only expenses`() {
        assertEquals(
            listOf("dinner", "paid-you", "you-paid", "undone"),
            ids(ActivityQuickFilter.ALL, ActivityFilter(people = setOf(sophia.userId))),
        )
        assertEquals(
            listOf("taxi", "dinner"),
            ids(ActivityQuickFilter.ALL, ActivityFilter(categories = setOf(ExpenseCategory.FOOD, ExpenseCategory.TRANSPORT))),
        )
        assertEquals(
            listOf("dinner"),
            ids(
                ActivityQuickFilter.YOU_PAID,
                ActivityFilter(period = ActivityPeriod.Week, people = setOf(sophia.userId), categories = setOf(ExpenseCategory.FOOD)),
            ),
        )
    }

    @Test
    fun `people are listed once, most recent first`() {
        assertEquals(listOf(jaime, sophia), rules.people(all))
    }
}
