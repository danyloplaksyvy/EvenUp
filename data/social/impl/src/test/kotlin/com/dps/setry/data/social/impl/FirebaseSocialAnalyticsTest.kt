package com.dps.setry.data.social.impl

import com.dps.setry.domain.social.api.SocialAnalyticsEvent
import com.dps.setry.domain.social.api.SocialAnalyticsEventName
import com.dps.setry.domain.social.api.SocialAnalyticsOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FirebaseSocialAnalyticsTest {
    @Test
    fun `analytics record contains only event name and bounded outcome`() {
        val record = SocialAnalyticsEvent(
            SocialAnalyticsEventName.FRIEND_REQUEST_SENT,
            SocialAnalyticsOutcome.RATE_LIMITED,
        ).toAnalyticsRecord()

        assertEquals("friend_request_sent", record.name)
        assertEquals(mapOf("outcome" to "rate_limited"), record.parameters)
        val serialized = record.toString()
        listOf("username", "displayName", "userId", "requestId", "token", "expenseId", "email")
            .forEach { forbidden -> assertFalse(serialized.contains(forbidden, ignoreCase = true)) }
    }

    @Test
    fun `all event names exactly match the PRD allowlist`() {
        assertEquals(
            setOf(
                "friends_screen_opened",
                "requests_screen_opened",
                "friend_search_started",
                "friend_search_result",
                "friend_search_no_result",
                "friend_request_sent",
                "friend_request_accepted",
                "friend_request_declined",
                "friend_request_cancelled",
                "friend_removed",
                "user_blocked",
                "user_unblocked",
                "invite_created",
                "invite_shared",
                "invite_opened",
                "invite_accepted",
                "invite_declined",
                "friend_selected_for_expense",
                "guest_selected_for_expense",
            ),
            SocialAnalyticsEventName.entries.map { it.wireName }.toSet(),
        )
    }
}
