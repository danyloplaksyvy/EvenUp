package com.dps.setry.domain.account.impl

import com.dps.setry.domain.account.api.AccountSessionFailureReason
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.StartScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DefaultFirstRunRulesTest {
    private val rules = DefaultFirstRunRules()

    @Test
    fun `the first run is shown once, to people who are signed out`() {
        assertEquals(StartScreen.ONBOARDING, rules.startScreen(false, AccountSessionState.SignedOut))
        assertEquals(StartScreen.HOME, rules.startScreen(true, AccountSessionState.SignedOut))
        assertNull(rules.startScreen(false, AccountSessionState.Resolving))
        assertEquals(StartScreen.HOME, rules.startScreen(true, AccountSessionState.Resolving))
        assertEquals(StartScreen.HOME, rules.startScreen(false, AccountSessionState.ActivationRequired))
        assertEquals(StartScreen.HOME, rules.startScreen(false, AccountSessionState.GoogleOnly))
        assertEquals(
            StartScreen.HOME,
            rules.startScreen(false, AccountSessionState.Failed(AccountSessionFailureReason.Network)),
        )
    }

    private fun suggestions(name: String, vararg numbers: Int) =
        rules.usernameSuggestions(name, numbers.toList()).map { it.value }

    @Test
    fun `usernames come from the name, then the name with a number`() {
        assertEquals(listOf("olha", "olha7", "olha42"), suggestions("Olha", 7, 42))
        assertEquals(listOf("danylo_plaksyvyi"), suggestions("  Danylo   Plaksyvyi "))
        assertEquals(listOf("zoe_lopez"), suggestions("Zoë López"))
    }

    @Test
    fun `short, odd or long names still give valid usernames`() {
        assertEquals(listOf("jo_setry"), suggestions("Jo"))
        assertEquals(listOf("setry_setry", "setry_setry5"), suggestions("Олена", 5))
        assertEquals(listOf("ann"), suggestions("42 Ann"))
        val long = suggestions("Maximiliana Alexandrovna Konstantinopolskaya", 123)
        assertEquals(listOf("maximiliana_alexandrovna", "maximiliana_alexandro123"), long)
    }
}
