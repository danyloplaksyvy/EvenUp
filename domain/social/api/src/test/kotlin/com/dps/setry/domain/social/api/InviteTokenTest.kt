package com.dps.setry.domain.social.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InviteTokenTest {
    @Test
    fun `accepts only a 43 character base64url token`() {
        val value = "a".repeat(42) + "_"

        assertEquals(value, InviteToken.parse(value)?.value)
        assertNull(InviteToken.parse("a".repeat(42)))
        assertNull(InviteToken.parse("a".repeat(42) + "+"))
        assertNull(InviteToken.parse("https://setry.app/i/$value"))
        assertNull(InviteToken.parse(null))
    }

    @Test
    fun `invitation URL accepts only configured Setry hosts and the exact path`() {
        val token = "a".repeat(43)

        assertEquals(token, parseSetryInvitationUrl("https://setry.app/i/$token")?.value)
        assertEquals(
            token,
            parseSetryInvitationUrl("https://setry-worker.danyaplaksyvy.workers.dev/i/$token")?.value,
        )
        assertNull(parseSetryInvitationUrl("http://setry.app/i/$token"))
        assertNull(parseSetryInvitationUrl("https://evil.test/i/$token"))
        assertNull(parseSetryInvitationUrl("https://setry.app.evil.test/i/$token"))
        assertNull(parseSetryInvitationUrl("https://setry.app/i/$token/extra"))
        assertNull(parseSetryInvitationUrl("https://setry.app:443/i/$token"))
    }
}
