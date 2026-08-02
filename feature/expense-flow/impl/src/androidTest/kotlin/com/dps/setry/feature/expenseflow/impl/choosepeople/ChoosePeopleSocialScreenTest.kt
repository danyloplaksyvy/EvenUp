package com.dps.setry.feature.expenseflow.impl.choosepeople

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.domain.participant.api.ParticipantSource
import com.dps.setry.domain.social.api.RelationshipState
import com.dps.setry.feature.expenseflow.impl.reviewexpense.LinkedParticipantConversionUiState
import com.dps.setry.feature.expenseflow.impl.reviewexpense.ReviewExpenseScreen
import com.dps.setry.feature.expenseflow.impl.reviewexpense.ReviewExpenseUiEvent
import com.dps.setry.feature.expenseflow.impl.reviewexpense.ReviewExpenseUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ChoosePeopleSocialScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun selectedPeopleExposeFriendAndGuestSourceLabels() {
        compose.setContent {
            SetryTheme {
                ChoosePeopleScreen(
                    uiState = ChoosePeopleUiState(
                        isLoading = false,
                        participants = listOf(
                            ChoosePeopleParticipantUiState(
                                id = "friend-ref",
                                name = "Alice",
                                colorIndex = 0,
                                linkedUserId = "alice-user",
                                source = ParticipantSource.FRIEND,
                            ),
                            ChoosePeopleParticipantUiState(
                                id = "guest-ref",
                                name = "Morgan",
                                colorIndex = 1,
                                source = ParticipantSource.REGISTERED_GUEST,
                            ),
                        ),
                        payerId = "friend-ref",
                    ),
                    onEvent = {},
                )
            }
        }

        compose.onNodeWithText("Friend").assertIsDisplayed()
        compose.onNodeWithText("Registered guest").assertIsDisplayed()
    }

    @Test
    fun nonFriendSearchExplainsExpenseVisibility() {
        compose.setContent {
            SetryTheme {
                ChoosePeopleScreen(
                    uiState = ChoosePeopleUiState(
                        isLoading = false,
                        remoteSuggestion = SocialPersonSuggestionUiState(
                            userId = "morgan-user",
                            name = "Morgan",
                            username = "morgan_user",
                            avatarUrl = null,
                            relationshipState = RelationshipState.NONE,
                        ),
                    ),
                    onEvent = {},
                )
            }
        }

        compose.onNodeWithText("Registered guests cannot see this expense unless you become friends before saving.")
            .assertIsDisplayed()
        compose.onNodeWithText("Send friend request").assertIsDisplayed()
    }

    @Test
    fun saveRaceRequiresExplicitConversionConfirmation() {
        var confirms = 0
        compose.setContent {
            SetryTheme {
                ReviewExpenseScreen(
                    uiState = ReviewExpenseUiState(
                        isLoading = false,
                        missingDraft = true,
                        pendingGuestConversions = listOf(
                            LinkedParticipantConversionUiState("friend-ref", "Alice"),
                        ),
                    ),
                    onEvent = { event ->
                        if (event == ReviewExpenseUiEvent.GuestConversionConfirmed) confirms++
                    },
                )
            }
        }

        compose.onNodeWithText("Keep people as guests?").assertIsDisplayed()
        compose.onNodeWithText("Convert and retry").performClick()
        assertEquals(1, confirms)
    }
}
