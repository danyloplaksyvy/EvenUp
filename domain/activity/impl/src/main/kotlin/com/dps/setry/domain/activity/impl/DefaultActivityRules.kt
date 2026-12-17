package com.dps.setry.domain.activity.impl

import com.dps.setry.domain.activity.api.ActivityActor
import com.dps.setry.domain.activity.api.ActivityEvent
import com.dps.setry.domain.activity.api.ActivityEventType
import com.dps.setry.domain.activity.api.ActivityExpenseRole
import com.dps.setry.domain.activity.api.ActivityFilter
import com.dps.setry.domain.activity.api.ActivityPayment
import com.dps.setry.domain.activity.api.ActivityPaymentStatus
import com.dps.setry.domain.activity.api.ActivityPeriod
import com.dps.setry.domain.activity.api.ActivityQuickFilter
import com.dps.setry.domain.activity.api.ActivityRules
import com.dps.setry.domain.activity.api.ExpenseCategory
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject

class DefaultActivityRules @Inject constructor() : ActivityRules {

    override fun categoryFor(title: String): ExpenseCategory {
        // The first word of the name that names a category decides it ("Birthday dinner" is a gift).
        val words = title.lowercase(Locale.ROOT).split(NON_LETTERS).filter { it.isNotEmpty() }
        for (word in words) {
            KEYWORDS[word]?.let { return it }
        }
        return ExpenseCategory.OTHER
    }

    override fun filter(
        events: List<ActivityEvent>,
        quick: ActivityQuickFilter,
        filter: ActivityFilter,
        today: LocalDate,
        zone: ZoneId,
    ): List<ActivityEvent> = events.filter { event ->
        matchesQuick(event, quick) && matchesPeriod(event, filter.period, today, zone) &&
            (filter.people.isEmpty() || event.actor?.userId in filter.people) &&
            (filter.categories.isEmpty() || event.category() in filter.categories)
    }

    override fun people(events: List<ActivityEvent>): List<ActivityActor> =
        events.sortedByDescending { it.occurredAtEpochMillis }
            .mapNotNull { it.actor }
            .distinctBy { it.userId }

    private fun ActivityEvent.category(): ExpenseCategory? =
        if (type == ActivityEventType.EXPENSE_CREATED) expenseTitle?.let(::categoryFor) else null

    private fun matchesQuick(event: ActivityEvent, quick: ActivityQuickFilter): Boolean = when (quick) {
        ActivityQuickFilter.ALL -> true
        ActivityQuickFilter.YOU_PAID ->
            event.expenseInvolvement?.paidByYou == true || event.payment?.let { it.youPaid && it.counts() } == true
        ActivityQuickFilter.YOU_OWE -> event.expenseInvolvement?.role == ActivityExpenseRole.BORROWED
        ActivityQuickFilter.SETTLED -> event.payment?.counts() == true
    }

    /** A payment that still counts; undone and not received ones settled nothing. */
    private fun ActivityPayment.counts(): Boolean =
        status == ActivityPaymentStatus.RECORDED || status == ActivityPaymentStatus.CONFIRMED

    private fun matchesPeriod(event: ActivityEvent, period: ActivityPeriod?, today: LocalDate, zone: ZoneId): Boolean {
        if (period == null) return true
        val day = Instant.ofEpochMilli(event.occurredAtEpochMillis).atZone(zone).toLocalDate()
        val (start, end) = when (period) {
            ActivityPeriod.Today -> today to today
            ActivityPeriod.Week -> today.minusDays(6) to today
            ActivityPeriod.Month -> today.minusDays(29) to today
            is ActivityPeriod.Range -> period.start to period.endInclusive
        }
        return !day.isBefore(start) && !day.isAfter(end)
    }

    private companion object {
        val NON_LETTERS = Regex("[^\\p{L}]+")

        val KEYWORDS: Map<String, ExpenseCategory> = buildMap {
            fun put(category: ExpenseCategory, vararg words: String) = words.forEach { put(it, category) }
            put(
                ExpenseCategory.FOOD,
                "dinner", "dinners", "lunch", "breakfast", "brunch", "restaurant", "cafe", "café", "coffee",
                "pizza", "sushi", "burger", "burgers", "food", "bar", "drinks", "beer", "beers", "wine", "pub",
                "takeaway", "snacks", "meal", "kebab", "dessert", "tapas", "ramen", "bbq", "picnic",
            )
            put(
                ExpenseCategory.TRANSPORT,
                "taxi", "uber", "bolt", "lyft", "cab", "bus", "train", "trains", "metro", "subway", "tram",
                "fuel", "gas", "petrol", "parking", "flight", "flights", "airport", "car", "rental", "ferry",
                "toll", "transport", "ride",
            )
            put(
                ExpenseCategory.TICKETS,
                "ticket", "tickets", "cinema", "movie", "movies", "concert", "museum", "theatre", "theater",
                "show", "festival", "entry", "zoo", "gig", "exhibition",
            )
            put(
                ExpenseCategory.GROCERIES,
                "groceries", "grocery", "supermarket", "market", "shopping", "tesco", "lidl", "aldi",
                "sainsbury", "sainsburys", "carrefour", "costco",
            )
            put(ExpenseCategory.GIFTS, "gift", "gifts", "present", "presents", "flowers", "birthday")
        }
    }
}
