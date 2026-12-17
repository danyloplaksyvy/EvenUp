package com.dps.setry.core.model

/**
 * Remembers the character each person picked (a key such as "CLOVER"), as the server reports it
 * in friends, balances, groups and Activity. Screens look people up by user id; anyone not
 * recorded, or who picked none, keeps the character derived from their id.
 */
interface PickedCharacterDirectory {
    fun record(userId: String, characterKey: String?)

    /** For tests and builds without people: records nothing. */
    object None : PickedCharacterDirectory {
        override fun record(userId: String, characterKey: String?) = Unit
    }
}
