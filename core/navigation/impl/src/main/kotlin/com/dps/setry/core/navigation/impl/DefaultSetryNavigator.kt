package com.dps.setry.core.navigation.impl

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.navigation3.runtime.NavKey
import com.dps.setry.core.navigation.api.SetryNavigator
import com.dps.setry.core.navigation.api.TopLevelDestination

class DefaultSetryNavigator(
    topLevelRoots: Map<TopLevelDestination, NavKey>,
) : SetryNavigator {
    private val roots = TopLevelDestination.entries.associateWith { destination ->
        requireNotNull(topLevelRoots[destination]) { "Missing root for $destination" }
    }
    private var stacks: Map<TopLevelDestination, MutableList<NavKey>> =
        roots.mapValuesTo(linkedMapOf()) { (_, root) -> mutableStateListOf(root) }
    private var expenseStack: MutableList<NavKey> = mutableStateListOf()

    private var selected by mutableStateOf(TopLevelDestination.HOME)
    private var expenseActive by mutableStateOf(false)

    override val backStack: SnapshotStateList<NavKey> = mutableStateListOf()

    override val selectedTopLevel: TopLevelDestination
        get() = selected

    override val currentDestination: NavKey
        get() = currentStack().last()

    override val isAtTopLevelRoot: Boolean
        get() = !expenseActive && currentPersistentStack().size == 1

    override val isExpenseFlowActive: Boolean
        get() = expenseActive

    init {
        updateRenderedStack()
    }

    override fun navigate(destination: NavKey) {
        currentStack().add(destination)
        updateRenderedStack()
    }

    override fun replaceAll(destination: NavKey) {
        currentStack().apply {
            clear()
            add(destination)
        }
        updateRenderedStack()
    }

    override fun selectTopLevel(destination: TopLevelDestination) {
        if (selected == destination) return
        selected = destination
        updateRenderedStack()
    }

    override fun resetTopLevel(destination: TopLevelDestination, root: NavKey) {
        stacks.getValue(destination).apply {
            clear()
            add(root)
        }
        if (selected == destination) updateRenderedStack()
    }

    override fun attachExpenseFlowStack(stack: MutableList<NavKey>, active: Boolean) {
        expenseStack = stack
        expenseActive = active && stack.isNotEmpty()
        updateRenderedStack()
    }

    override fun startExpenseFlow(root: NavKey) {
        expenseStack.apply {
            clear()
            add(root)
        }
        expenseActive = true
        updateRenderedStack()
    }

    override fun resetExpenseFlow(root: NavKey) = startExpenseFlow(root)

    override fun dismissExpenseFlow() {
        expenseActive = false
        expenseStack.clear()
        updateRenderedStack()
    }

    override fun attachTopLevelStacks(
        stacks: Map<TopLevelDestination, MutableList<NavKey>>,
        selected: TopLevelDestination,
    ) {
        TopLevelDestination.entries.forEach { destination ->
            requireNotNull(stacks[destination]) { "Missing saveable stack for $destination" }
                .apply { if (isEmpty()) add(roots.getValue(destination)) }
        }
        this.stacks = stacks
        this.selected = selected
        updateRenderedStack()
    }

    override fun openDeepLink(
        destination: TopLevelDestination,
        syntheticStack: List<NavKey>,
    ) {
        require(syntheticStack.isNotEmpty()) { "A deep-link stack must contain its root." }
        // A tapped notification or link is where the user wants to go: the full-screen expense flow
        // (for example its Saved screen) would otherwise stay drawn on top of it.
        expenseActive = false
        expenseStack.clear()
        stacks.getValue(destination).apply {
            clear()
            addAll(syntheticStack)
        }
        selected = destination
        updateRenderedStack()
    }

    override fun navigateBack(): Boolean {
        val current = currentStack()
        if (current.size > 1) {
            current.removeLastOrNull()
            updateRenderedStack()
            return true
        }
        if (expenseActive) return false
        if (selected != TopLevelDestination.HOME) {
            selected = TopLevelDestination.HOME
            updateRenderedStack()
            return true
        }
        return false
    }

    private fun currentStack(): MutableList<NavKey> =
        if (expenseActive) expenseStack else currentPersistentStack()

    private fun currentPersistentStack(): MutableList<NavKey> = stacks.getValue(selected)

    private fun updateRenderedStack() {
        backStack.clear()
        backStack.addAll(stacks.getValue(TopLevelDestination.HOME))
        if (selected != TopLevelDestination.HOME) {
            backStack.addAll(stacks.getValue(selected))
        }
        if (expenseActive) backStack.addAll(expenseStack)
    }
}
