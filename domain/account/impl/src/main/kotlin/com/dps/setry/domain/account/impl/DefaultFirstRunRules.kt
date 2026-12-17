package com.dps.setry.domain.account.impl

import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.FirstRunRules
import com.dps.setry.domain.account.api.StartScreen
import com.dps.setry.domain.account.api.Username
import java.text.Normalizer
import java.util.Locale

class DefaultFirstRunRules : FirstRunRules {

    override fun startScreen(firstRunSeen: Boolean, session: AccountSessionState): StartScreen? = when {
        // Wait for the account even when the first run was seen, so Home opens with the right name.
        session == AccountSessionState.Resolving -> null
        firstRunSeen -> StartScreen.HOME
        session == AccountSessionState.SignedOut -> StartScreen.ONBOARDING
        // Signed in in any way (or the account could not be read): they already know the app.
        else -> StartScreen.HOME
    }

    override fun usernameSuggestions(name: String, numbers: List<Int>): List<Username> {
        val base = base(name)
        val withNumbers = numbers.map { number ->
            val suffix = number.toString()
            base.take(MAX_LENGTH - suffix.length).trimEnd('_') + suffix
        }
        return (listOf(base) + withNumbers).distinct().mapNotNull(Username::parse)
    }

    /** "Danylo Plaksyvyi" → "danylo_plaksyvyi"; letters outside a–z are dropped after removing accents. */
    private fun base(name: String): String {
        val words = Normalizer.normalize(name, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase(Locale.ROOT)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotEmpty() }
        var candidate = words.joinToString("_").take(MAX_LENGTH).trimEnd('_')
        candidate = candidate.trimStart { !it.isLetter() }
        if (candidate.length < MIN_LENGTH) candidate = (candidate.ifEmpty { FALLBACK } + "_" + FALLBACK).take(MAX_LENGTH)
        return candidate
    }

    private companion object {
        const val MIN_LENGTH = 3
        const val MAX_LENGTH = 24
        const val FALLBACK = "setry"
    }
}
