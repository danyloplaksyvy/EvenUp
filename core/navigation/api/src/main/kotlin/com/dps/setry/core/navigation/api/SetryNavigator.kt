package com.dps.setry.core.navigation.api

import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.navigation3.runtime.NavKey

interface SetryNavigator {
    val backStack: SnapshotStateList<NavKey>

    fun navigate(destination: NavKey)

    fun replaceAll(destination: NavKey)

    fun navigateBack(): Boolean
}
