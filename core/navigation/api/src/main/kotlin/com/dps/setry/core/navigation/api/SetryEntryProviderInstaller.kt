package com.dps.setry.core.navigation.api

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey

fun interface SetryEntryProviderInstaller {
    fun install(scope: EntryProviderScope<NavKey>)
}
