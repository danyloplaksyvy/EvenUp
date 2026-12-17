package com.dps.setry

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryTab
import com.dps.setry.core.designsystem.api.SetryTabBar
import com.dps.setry.core.designsystem.api.SetryTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SetryNavigationBarTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun fourTabsSurroundAddWhichIsAnActionNotATab() {
        var addClicks = 0
        val selections = mutableListOf<Int>()
        compose.setContent {
            SetryTheme {
                SetryTabBar(
                    tabs = listOf(
                        SetryTab(SetryIcon.Home, "Home"),
                        SetryTab(SetryIcon.Users, "Groups"),
                        SetryTab(
                            SetryIcon.Smile,
                            "Friends",
                            accessibilityLabel = "Friends, 7 pending requests",
                            badgeCount = 7,
                        ),
                        SetryTab(
                            SetryIcon.Clock,
                            "Activity",
                            accessibilityLabel = "Activity, 3 unread",
                            badgeCount = 3,
                        ),
                    ),
                    selectedIndex = 0,
                    onSelect = { selections += it },
                    addContentDescription = "Add expense",
                    onAdd = { addClicks++ },
                )
            }
        }

        compose.onNodeWithContentDescription("Home").assertIsSelected().assertIsDisplayed()
        compose.onNodeWithContentDescription("Groups").assertIsNotSelected().performClick()
        compose.onNodeWithContentDescription("Friends, 7 pending requests").assertIsDisplayed()
        compose.onNodeWithText("7", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Activity, 3 unread").performClick()
        compose.onNodeWithContentDescription("Add expense").assertIsDisplayed().performClick()

        assertEquals(listOf(1, 3), selections)
        assertEquals(1, addClicks)
    }
}
