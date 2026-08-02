package com.dps.evenup.domain.account.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FriendsReadyAccountModelsTest {
    @Test
    fun usernameNormalizesAndAcceptsThePublicContract() {
        assertEquals("dana_user", Username.parse(" Dana_User ")?.value)
    }

    @Test
    fun usernameRejectsInvalidDiscoveryValues() {
        listOf("ab", "1dana", "dana__user", "dana-lee", "dana_", "a".repeat(25)).forEach {
            assertNull(it, Username.parse(it))
        }
    }
}
