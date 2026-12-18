package com.dps.setry.domain.account.api

/** Where the app opens. */
enum class StartScreen { ONBOARDING, HOME }

interface FirstRunRules {
    /**
     * Where to open, or null while the account is still being worked out (the splash stays),
     * also for people who saw the first run, so Home never greets them before their name is known.
     * The first run is shown once per install, and only to people who are signed out.
     */
    fun startScreen(firstRunSeen: Boolean, session: AccountSessionState): StartScreen?

    /**
     * Usernames to try for [name], best first. Each is a valid [Username]; later ones add a
     * number from [numbers] in case the earlier ones are taken.
     */
    fun usernameSuggestions(name: String, numbers: List<Int>): List<Username>
}
