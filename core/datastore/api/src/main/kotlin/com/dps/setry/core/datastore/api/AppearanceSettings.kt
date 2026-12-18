package com.dps.setry.core.datastore.api

import kotlinx.coroutines.flow.Flow

/** The person's theme choice on this device (Redesign v2 Phase 7f). Dark is a PRO benefit. */
interface AppearanceSettings {
    /** True once the person chose the dark theme; whether it shows also depends on PRO. */
    fun observeDarkChosen(): Flow<Boolean>

    suspend fun setDarkChosen(dark: Boolean)
}
