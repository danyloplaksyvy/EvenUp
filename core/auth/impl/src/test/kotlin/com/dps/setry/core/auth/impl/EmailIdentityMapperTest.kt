package com.dps.setry.core.auth.impl

import com.dps.setry.core.auth.api.AuthProviderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EmailIdentityMapperTest {
    @Test
    fun `a verified email becomes an email identity without a photo`() {
        val identity = mapEmailIdentity(email = " olha@example.com ", displayName = null, isEmailVerified = true)

        assertEquals(AuthProviderType.Email, identity?.provider)
        assertEquals("olha@example.com", identity?.email)
        assertNull(identity?.photoUrl)
        assertNull(identity?.displayName)
    }

    @Test
    fun `an unverified or missing email is not signed in`() {
        assertNull(mapEmailIdentity(email = "olha@example.com", displayName = null, isEmailVerified = false))
        assertNull(mapEmailIdentity(email = " ", displayName = null, isEmailVerified = true))
        assertNull(mapEmailIdentity(email = null, displayName = null, isEmailVerified = true))
    }
}
