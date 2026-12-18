package com.dps.setry.core.datastore.impl

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.dps.setry.core.datastore.api.AppearanceSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class PreferencesAppearanceSettings(
    private val dataStore: DataStore<Preferences>,
) : AppearanceSettings {
    override fun observeDarkChosen(): Flow<Boolean> =
        dataStore.data.map { it[DARK_THEME] ?: false }.distinctUntilChanged()

    override suspend fun setDarkChosen(dark: Boolean) {
        dataStore.edit { it[DARK_THEME] = dark }
    }

    private companion object {
        val DARK_THEME = booleanPreferencesKey("appearance_dark_theme")
    }
}
