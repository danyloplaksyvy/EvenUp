package com.dps.setry.characters

import androidx.compose.runtime.mutableStateMapOf
import com.dps.setry.core.model.PickedCharacterDirectory

/**
 * The picked characters as Compose state, so a screen redraws a person's avatar as soon as a
 * response tells us their character. Kept in memory only; responses fill it on every start.
 */
class ComposePickedCharacters : PickedCharacterDirectory {
    val characters = mutableStateMapOf<String, String>()

    override fun record(userId: String, characterKey: String?) {
        if (characterKey == null) characters.remove(userId) else characters[userId] = characterKey
    }
}
