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
    fun `Friends is the exit root and Activity keeps an independent stack`() {
        val navigator = navigator()
        assertEquals(FriendsRoot, navigator.currentDestination)
        assertFalse(navigator.navigateBack())

        navigator.navigate(FriendProfile)
        navigator.selectTopLevel(TopLevelDestination.ACTIVITY)
        navigator.navigate(ActivityDetail)
        navigator.selectTopLevel(TopLevelDestination.FRIENDS)

        assertEquals(FriendProfile, navigator.currentDestination)
        navigator.selectTopLevel(TopLevelDestination.ACTIVITY)
        assertEquals(ActivityDetail, navigator.currentDestination)
    }

    @Test
    fun `back from Activity root returns to Friends`() {
        val navigator = navigator()
        navigator.selectTopLevel(TopLevelDestination.ACTIVITY)

        assertTrue(navigator.navigateBack())
        assertEquals(TopLevelDestination.FRIENDS, navigator.selectedTopLevel)
        assertEquals(FriendsRoot, navigator.currentDestination)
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
    }

    @Test
    fun `saveable persistent and expense stacks restore after recreation`() {
        val navigator = navigator()
        val friends = mutableStateListOf<NavKey>(FriendsRoot, FriendProfile)
        val activity = mutableStateListOf<NavKey>(ActivityRoot, ActivityDetail)
        val expense = mutableStateListOf<NavKey>(ExpenseRoot, ExpenseDetail)
        navigator.attachTopLevelStacks(
            mapOf(
                TopLevelDestination.FRIENDS to friends,
                TopLevelDestination.ACTIVITY to activity,
            ),
            TopLevelDestination.ACTIVITY,
        )
        navigator.attachExpenseFlowStack(expense, active = true)

        assertEquals(ExpenseDetail, navigator.currentDestination)
        navigator.dismissExpenseFlow()
        assertEquals(ActivityDetail, navigator.currentDestination)
    }

    private fun navigator() = DefaultSetryNavigator(
        mapOf(
            TopLevelDestination.FRIENDS to FriendsRoot,
            TopLevelDestination.ACTIVITY to ActivityRoot,
        ),
    )
}

@Serializable private data object FriendsRoot : NavKey
@Serializable private data object FriendProfile : NavKey
@Serializable private data object ActivityRoot : NavKey
@Serializable private data object ActivityDetail : NavKey
@Serializable private data object ExpenseRoot : NavKey
@Serializable private data object ExpenseDetail : NavKey
@Serializable private data object Invitation : NavKey
