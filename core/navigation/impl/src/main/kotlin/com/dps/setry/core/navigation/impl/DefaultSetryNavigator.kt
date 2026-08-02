package com.dps.setry.core.navigation.impl

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.navigation3.runtime.NavKey
import com.dps.setry.core.navigation.api.SetryNavigator

class DefaultSetryNavigator(
    startDestination: NavKey,
) : SetryNavigator {
    override val backStack: SnapshotStateList<NavKey> = mutableStateListOf(startDestination)

    override fun navigate(destination: NavKey) {
        backStack.add(destination)
    }

    override fun replaceAll(destination: NavKey) {
        backStack.clear()
        backStack.add(destination)
    }

    override fun navigateBack(): Boolean {
        if (backStack.size <= 1) {
            return false
        }
        backStack.removeLastOrNull()
        return true
    }
}
