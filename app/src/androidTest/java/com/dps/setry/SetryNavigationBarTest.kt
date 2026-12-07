package com.dps.setry

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.dps.setry.core.designsystem.api.SetryNavigationBar
import com.dps.setry.core.designsystem.api.SetryNavigationBarAction
import com.dps.setry.core.designsystem.api.SetryNavigationBarItem
import com.dps.setry.core.designsystem.api.SetryTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SetryNavigationBarTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun friendsAndActivityAreTabsWhileAddIsAnAction() {
        var addClicks = 0
        var activityClicks = 0
        compose.setContent {
            SetryTheme {
                SetryNavigationBar {
                    SetryNavigationBarItem(
                        selected = true,
                        onClick = {},
                        label = "Friends",
                        badgeCount = 7,
                        accessibilityLabel = "Friends, 7 pending requests",
                        icon = { Text("F") },
                    )
                    SetryNavigationBarAction(
                        onClick = { addClicks++ },
                        label = "Add",
                        icon = { Text("+") },
                    )
                    SetryNavigationBarItem(
                        selected = false,
                        onClick = { activityClicks++ },
                        label = "Activity",
                        badgeCount = 3,
                        accessibilityLabel = "Activity, 3 unread",
                        icon = { Text("A") },
                    )
                }
            }
        }

        compose.onNodeWithContentDescription("Friends, 7 pending requests")
            .assertIsSelected()
            .assertIsDisplayed()
        compose.onNodeWithContentDescription("Add")
            .assertIsDisplayed()
            .performClick()
        compose.onNodeWithContentDescription("Activity, 3 unread")
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, addClicks)
        assertEquals(1, activityClicks)
    }
}
