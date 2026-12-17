package com.dps.setry.domain.activity.api

import com.dps.setry.core.model.UserId
import java.time.LocalDate
import java.time.ZoneId

/** The categories of the Activity filter (Figma 25). */
enum class ExpenseCategory { FOOD, TRANSPORT, TICKETS, GROCERIES, GIFTS, OTHER }

/** The chips above the timeline (Figma 24). */
enum class ActivityQuickFilter { ALL, YOU_PAID, YOU_OWE, SETTLED }

/** The When section of the filter sheet. Days are local calendar days. */
sealed interface ActivityPeriod {
    data object Today : ActivityPeriod
    /** Today and the six days before it. */
    data object Week : ActivityPeriod
    /** Today and the 29 days before it. */
    data object Month : ActivityPeriod
    data class Range(val start: LocalDate, val endInclusive: LocalDate) : ActivityPeriod
}

data class ActivityFilter(
    val period: ActivityPeriod? = null,
    val people: Set<UserId> = emptySet(),
    val categories: Set<ExpenseCategory> = emptySet(),
) {
    val isEmpty: Boolean get() = period == null && people.isEmpty() && categories.isEmpty()
}

interface ActivityRules {
    /** A category from the expense name; [ExpenseCategory.OTHER] when no keyword matches. */
    fun categoryFor(title: String): ExpenseCategory

    /** The notes that pass the chip and the filter, in the given order. */
    fun filter(
        events: List<ActivityEvent>,
        quick: ActivityQuickFilter,
        filter: ActivityFilter,
        today: LocalDate,
        zone: ZoneId,
    ): List<ActivityEvent>

    /** The people in the notes, most recent first, once each: the choices for Who. */
    fun people(events: List<ActivityEvent>): List<ActivityActor>
}
