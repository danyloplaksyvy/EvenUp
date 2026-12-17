package com.dps.setry.core.navigation.impl

import androidx.compose.runtime.mutableStateListOf
import androidx.navigation3.runtime.NavKey
import com.dps.setry.core.navigation.api.TopLevelDestination
import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultSetryNavigatorTest {
    @Test
    fun `Home is the start and exit root`() {
        val navigator = navigator()
        assertEquals(TopLevelDestination.HOME, navigator.selectedTopLevel)
        assertEquals(HomeRoot, navigator.currentDestination)
        assertTrue(navigator.isAtTopLevelRoot)
        assertFalse(navigator.navigateBack())
    }

    @Test
    fun `each tab keeps an independent stack`() {
        val navigator = navigator()
        navigator.selectTopLevel(TopLevelDestination.FRIENDS)
        navigator.navigate(FriendProfile)
        navigator.selectTopLevel(TopLevelDestination.ACTIVITY)
        navigator.navigate(ActivityDetail)
        navigator.selectTopLevel(TopLevelDestination.GROUPS)
        assertEquals(GroupsRoot, navigator.currentDestination)

        navigator.selectTopLevel(TopLevelDestination.FRIENDS)
        assertEquals(FriendProfile, navigator.currentDestination)
        navigator.selectTopLevel(TopLevelDestination.ACTIVITY)
        assertEquals(ActivityDetail, navigator.currentDestination)
    }

    @Test
    fun `back from any other tab root returns to Home`() {
        listOf(
            TopLevelDestination.GROUPS,
            TopLevelDestination.FRIENDS,
            TopLevelDestination.ACTIVITY,
        ).forEach { tab ->
            val navigator = navigator()
            navigator.selectTopLevel(tab)

            assertTrue(navigator.navigateBack())
            assertEquals(TopLevelDestination.HOME, navigator.selectedTopLevel)
            assertEquals(HomeRoot, navigator.currentDestination)
        }
    }

    @Test
    fun `rendered stack is Home plus the selected tab`() {
        val navigator = navigator()
        navigator.selectTopLevel(TopLevelDestination.FRIENDS)
        navigator.navigate(FriendProfile)

        assertEquals(listOf(HomeRoot, FriendsRoot, FriendProfile), navigator.backStack.toList())
        navigator.selectTopLevel(TopLevelDestination.HOME)
        assertEquals(listOf(HomeRoot), navigator.backStack.toList())
    }

    @Test
    fun `expense overlay restores its exact Activity origin`() {
        val navigator = navigator()
        val expenseStack = mutableStateListOf<NavKey>(ExpenseRoot)
        navigator.attachExpenseFlowStack(expenseStack, active = false)
        navigator.selectTopLevel(TopLevelDestination.ACTIVITY)
        navigator.navigate(ActivityDetail)

        navigator.startExpenseFlow(ExpenseRoot)
        navigator.navigate(ExpenseDetail)
        assertEquals(ExpenseDetail, navigator.currentDestination)
        assertTrue(navigator.navigateBack())
        assertFalse(navigator.navigateBack()) // root requests the close coordinator

        navigator.dismissExpenseFlow()
        assertEquals(ActivityDetail, navigator.currentDestination)
        assertEquals(TopLevelDestination.ACTIVITY, navigator.selectedTopLevel)
    }

    @Test
    fun `deep link builds a Friends synthetic stack`() {
        val navigator = navigator()
        navigator.openDeepLink(TopLevelDestination.FRIENDS, listOf(FriendsRoot, Invitation))
        assertEquals(Invitation, navigator.currentDestination)
        assertTrue(navigator.navigateBack())
        assertEquals(FriendsRoot, navigator.currentDestination)
        assertTrue(navigator.navigateBack())
        assertEquals(HomeRoot, navigator.currentDestination)
    }

    @Test
    fun `deep link closes an open expense flow so its target is visible`() {
        val navigator = navigator()
        navigator.startExpenseFlow(ExpenseRoot)
        navigator.navigate(ExpenseDetail)

        navigator.openDeepLink(TopLevelDestination.FRIENDS, listOf(FriendsRoot, FriendProfile))

        assertEquals(FriendProfile, navigator.currentDestination)
        assertEquals(TopLevelDestination.FRIENDS, navigator.selectedTopLevel)
        assertTrue(navigator.navigateBack())
        assertEquals(FriendsRoot, navigator.currentDestination)
    }

    @Test
    fun `saveable persistent and expense stacks restore after recreation`() {
        val navigator = navigator()
        val activity = mutableStateListOf<NavKey>(ActivityRoot, ActivityDetail)
        val expense = mutableStateListOf<NavKey>(ExpenseRoot, ExpenseDetail)
        navigator.attachTopLevelStacks(
            mapOf(
                TopLevelDestination.HOME to mutableStateListOf(HomeRoot),
                TopLevelDestination.GROUPS to mutableStateListOf(),
                TopLevelDestination.FRIENDS to mutableStateListOf(FriendsRoot, FriendProfile),
                TopLevelDestination.ACTIVITY to activity,
            ),
            TopLevelDestination.ACTIVITY,
        )
        navigator.attachExpenseFlowStack(expense, active = true)

        assertEquals(ExpenseDetail, navigator.currentDestination)
        navigator.dismissExpenseFlow()
        assertEquals(ActivityDetail, navigator.currentDestination)
        navigator.selectTopLevel(TopLevelDestination.GROUPS)
        assertEquals(GroupsRoot, navigator.currentDestination)
    }

    private fun navigator() = DefaultSetryNavigator(
        mapOf(
            TopLevelDestination.HOME to HomeRoot,
            TopLevelDestination.GROUPS to GroupsRoot,
            TopLevelDestination.FRIENDS to FriendsRoot,
            TopLevelDestination.ACTIVITY to ActivityRoot,
        ),
    )
}

@Serializable private data object HomeRoot : NavKey
@Serializable private data object GroupsRoot : NavKey
@Serializable private data object FriendsRoot : NavKey
@Serializable private data object FriendProfile : NavKey
@Serializable private data object ActivityRoot : NavKey
@Serializable private data object ActivityDetail : NavKey
@Serializable private data object ExpenseRoot : NavKey
@Serializable private data object ExpenseDetail : NavKey
@Serializable private data object Invitation : NavKey
