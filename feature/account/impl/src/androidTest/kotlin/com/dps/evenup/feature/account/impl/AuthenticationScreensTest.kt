package com.dps.evenup.feature.account.impl

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.dps.evenup.core.auth.api.AuthIdentity
import com.dps.evenup.core.auth.api.AuthProviderType
import com.dps.evenup.core.auth.api.AuthSessionState
import com.dps.evenup.core.designsystem.api.EvenUpTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AuthenticationScreensTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun contextualGoogleScreenExplainsTheProtectedActionAndSupportsCancellation() {
        var cancelled = false
        compose.setContent {
            EvenUpTheme {
                GoogleAuthenticationScreen(
                    state = AuthenticationUiState(session = AuthSessionState.SignedOut),
                    reason = "Sign in to use AI expense extraction.",
                    onGoogle = {},
                    onCancel = { cancelled = true },
                )
            }
        }

        compose.onNodeWithText("Continue with Google").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("Sign in to use AI expense extraction.").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        assertTrue(cancelled)
    }

    @Test
    fun authenticationErrorsAreVisibleAndSignedInStatusContainsNoEmail() {
        compose.setContent {
            EvenUpTheme {
                AuthenticationStatusScreen(
                    state = AuthenticationUiState(
                        session = AuthSessionState.Authenticated(
                            AuthIdentity(
                                providerUserId = "not-rendered",
                                provider = AuthProviderType.Google,
                                isEmailVerified = false,
                            ),
                        ),
                        errorMessage = "This app installation could not be verified. [INVALID_APP_CHECK_TOKEN]",
                    ),
                    onSignIn = {},
                    onSignOut = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("Signed in with Google").assertIsDisplayed()
        compose.onNodeWithText("Sign out").assertIsDisplayed()
        compose.onNodeWithText("This app installation could not be verified.", substring = true)
            .assertTextContains("INVALID_APP_CHECK_TOKEN")
    }
}
