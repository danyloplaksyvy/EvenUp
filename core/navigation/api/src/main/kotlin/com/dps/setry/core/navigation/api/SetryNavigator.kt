package com.dps.setry.core.navigation.api

import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.navigation3.runtime.NavKey

/** Tabs of the app shell, in tab bar order. [HOME] is the exit root. */
enum class TopLevelDestination {
    HOME,
    GROUPS,
    FRIENDS,
    ACTIVITY,
}

interface SetryNavigator {
    /** Compatibility view of the active persistent stack plus the transient flow. */
    val backStack: SnapshotStateList<NavKey>

    val selectedTopLevel: TopLevelDestination

    val currentDestination: NavKey

    val isAtTopLevelRoot: Boolean

    val isExpenseFlowActive: Boolean

    fun navigate(destination: NavKey)

    /** Replaces the currently selected tab's stack. */
    fun replaceAll(destination: NavKey)

    fun selectTopLevel(destination: TopLevelDestination)

    fun resetTopLevel(destination: TopLevelDestination, root: NavKey)

    fun attachExpenseFlowStack(stack: MutableList<NavKey>, active: Boolean)

    fun startExpenseFlow(root: NavKey)

    fun resetExpenseFlow(root: NavKey)

    fun dismissExpenseFlow()

    /** Attaches Compose-owned saveable stacks after configuration or process recreation. */
    fun attachTopLevelStacks(
        stacks: Map<TopLevelDestination, MutableList<NavKey>>,
        selected: TopLevelDestination,
    )

    fun openDeepLink(
        destination: TopLevelDestination,
        syntheticStack: List<NavKey>,
    )

    fun navigateBack(): Boolean
}
