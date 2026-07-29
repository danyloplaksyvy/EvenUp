package com.dps.evenup.feature.account.impl

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.dps.evenup.core.auth.api.AuthIdentity
import com.dps.evenup.core.auth.api.AuthProviderType
import com.dps.evenup.core.auth.api.AuthSessionState
import com.dps.evenup.core.designsystem.api.EvenUpTheme
import com.dps.evenup.feature.account.api.AuthenticationReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AuthenticationScreensTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aiDescriptionSignInExplainsTheProtectedActionAndSupportsCancellation() {
        var cancelled = false
        compose.setContent {
            EvenUpTheme {
                ContextualGoogleSignInScreen(
                    state = AuthenticationUiState(session = AuthSessionState.SignedOut),
                    reason = AuthenticationReason.AiDescription,
                    onGoogle = {},
                    onCancel = { cancelled = true },
                )
            }
        }

        compose.onNodeWithText("Sign in").assertIsDisplayed()
        compose.onNodeWithText("Sign in to organize this expense").assertIsDisplayed()
        compose.onNodeWithText("Continue with Google").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText(
            "Google verifies your sign-in. EvenUp does not send your expense details to Google.",
        ).assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()

        assertTrue(cancelled)
    }

    @Test
    fun contextualReasonsUseDistinctProductCopy() {
        compose.setContent {
            EvenUpTheme {
                ContextualGoogleSignInScreen(
                    state = AuthenticationUiState(session = AuthSessionState.SignedOut),
                    reason = AuthenticationReason.ReceiptScan,
                    onGoogle = {},
                    onCancel = {},
                )
            }
        }

        compose.onNodeWithText("Sign in to scan receipts").assertIsDisplayed()
        compose.onNodeWithText(
            "Google sign-in is required before EvenUp parses a receipt with AI.",
        ).assertIsDisplayed()
    }

    @Test
    fun busyAndErrorStatesAreActionableAndExposeOnlyDevDiagnosticCode() {
        compose.setContent {
            EvenUpTheme {
                ContextualGoogleSignInScreen(
                    state = AuthenticationUiState(
                        session = AuthSessionState.SignedOut,
                        isBusy = true,
                        busyOperation = AuthenticationOperation.SignIn,
                        error = AuthenticationUiError(
                            category = AuthenticationErrorCategory.Network,
                            diagnosticCode = "NETWORK",
                        ),
                    ),
                    reason = AuthenticationReason.AiClarification,
                    onGoogle = {},
                    onCancel = {},
                )
            }
        }

        compose.onNodeWithText("Signing in…").assertIsDisplayed()
        compose.onNodeWithText("Continue with Google").assertIsNotEnabled()
        compose.onNodeWithText("Cancel").assertIsNotEnabled()
        compose.onNodeWithText(
            "Check your internet connection and try again. [NETWORK]",
        ).assertIsDisplayed()
    }

    @Test
    fun signedInAccountShowsEphemeralIdentityAndFeatureAvailability() {
        compose.setContent {
            EvenUpTheme {
                AccountScreen(
                    state = AuthenticationUiState(
                        session = AuthSessionState.Authenticated(
                            identity = AuthIdentity(
                                provider = AuthProviderType.Google,
                                displayName = "Taylor Example",
                                email = "taylor@example.test",
                                photoUrl = null,
                                isEmailVerified = true,
                            ),
                        ),
                    ),
                    onSignIn = {},
                    onSignOut = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("Account").assertIsDisplayed()
        compose.onNodeWithText("Taylor Example").assertIsDisplayed()
        compose.onNodeWithText("taylor@example.test").assertIsDisplayed()
        compose.onAllNodesWithText("Signed in with Google").assertCountEquals(2)
        compose.onAllNodesWithText("Enabled").assertCountEquals(2)
        compose.onNodeWithText("Available without sign-in").assertIsDisplayed()
        compose.onNodeWithText("Sign out").assertIsDisplayed()
    }

    @Test
    fun signedInIdentityWrapsWithoutClippingAtLargeText() {
        val longName = "Taylor Morgan Example With A Long Google Display Name"
        val longEmail = "taylor.morgan.with.a.long.address@example.test"
        compose.setContent {
            val deviceDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = deviceDensity.density,
                    fontScale = 2f,
                ),
            ) {
                EvenUpTheme {
                    AccountScreen(
                        state = AuthenticationUiState(
                            session = AuthSessionState.Authenticated(
                                identity = AuthIdentity(
                                    provider = AuthProviderType.Google,
                                    displayName = longName,
                                    email = longEmail,
                                    photoUrl = null,
                                    isEmailVerified = true,
                                ),
                            ),
                        ),
                        onSignIn = {},
                        onSignOut = {},
                        onBack = {},
                    )
                }
            }
        }

        compose.onNodeWithText(longName).assertIsDisplayed()
        compose.onNodeWithText(longEmail).assertIsDisplayed()
    }

    @Test
    fun signedOutAccountKeepsManualFeaturesAvailableAndSignsInInPlace() {
        var signInCount = 0
        compose.setContent {
            EvenUpTheme {
                AccountScreen(
                    state = AuthenticationUiState(session = AuthSessionState.SignedOut),
                    onSignIn = { signInCount += 1 },
                    onSignOut = {},
                    onBack = {},
                )
            }
        }

        compose.onAllNodesWithText("Not signed in").assertCountEquals(2)
        compose.onAllNodesWithText("Google sign-in required").assertCountEquals(2)
        compose.onNodeWithText("Available without sign-in").assertIsDisplayed()
        compose.onNodeWithText("Continue with Google").performClick()

        assertEquals(1, signInCount)
    }

    @Test
    fun signOutAlwaysRequiresConfirmation() {
        var signedOut = false
        compose.setContent {
            EvenUpTheme {
                AccountScreen(
                    state = AuthenticationUiState(
                        session = AuthSessionState.Authenticated(
                            identity = AuthIdentity(
                                provider = AuthProviderType.Google,
                                displayName = null,
                                email = null,
                                photoUrl = null,
                                isEmailVerified = false,
                            ),
                        ),
                    ),
                    onSignIn = {},
                    onSignOut = { signedOut = true },
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("Google account").assertIsDisplayed()
        compose.onNodeWithText("Sign out").performClick()
        compose.onNodeWithText("Sign out of EvenUp?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        assertFalse(signedOut)

        compose.onNodeWithText("Sign out").performClick()
        compose.onNodeWithText("Sign out of EvenUp?").assertIsDisplayed()
        compose.onAllNodesWithText("Sign out")[1].performClick()
        assertTrue(signedOut)
    }
}
