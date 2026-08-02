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
import com.dps.evenup.data.account.api.LegalAcceptanceRepository
import com.dps.evenup.domain.account.api.Account
import com.dps.evenup.domain.account.api.AccountId
import com.dps.evenup.domain.account.api.AccountState
import com.dps.evenup.domain.account.api.AccountSessionState
import com.dps.evenup.domain.account.api.AvatarState
import com.dps.evenup.domain.account.api.Profile
import com.dps.evenup.domain.account.api.ProfileAvatar
import com.dps.evenup.domain.account.api.ProfileVersion
import com.dps.evenup.domain.account.api.Username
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

    @Test
    fun googleOnlyAccountOffersExplicitProfileSetup() {
        compose.setContent {
            EvenUpTheme {
                AccountScreen(
                    state = AuthenticationUiState(
                        session = authenticatedSession(),
                        accountSession = AccountSessionState.ActivationRequired,
                    ),
                    onSignIn = {}, onSignOut = {}, onBack = {},
                )
            }
        }

        compose.onNodeWithText("Set up EvenUp profile").assertIsDisplayed()
        compose.onNodeWithText("Available without sign-in").assertIsDisplayed()
    }

    @Test
    fun readyAccountShowsServerProfileUsername() {
        compose.setContent {
            EvenUpTheme {
                AccountScreen(
                    state = AuthenticationUiState(
                        session = authenticatedSession(),
                        accountSession = AccountSessionState.Ready(readyAccount()),
                    ),
                    onSignIn = {}, onSignOut = {}, onBack = {},
                )
            }
        }

        compose.onNodeWithText("Dana Server").assertIsDisplayed()
        compose.onNodeWithText("@dana_user").assertIsDisplayed()
        compose.onNodeWithText("Edit profile").assertIsDisplayed()
    }

    @Test
    fun setupRequiresLegalAcceptanceBeforeCreation() {
        compose.setContent {
            EvenUpTheme {
                AccountSetupScreen(
                    state = AuthenticationUiState(
                        session = authenticatedSession(),
                        accountSession = AccountSessionState.ActivationRequired,
                        displayName = "Dana",
                        username = "dana_user",
                    ),
                    legal = testLegal,
                    onDisplayNameChange = {}, onUsernameChange = {}, onCheckUsername = {},
                    onImportPhotoChange = {}, onAcceptedTermsChange = {}, onContinue = {}, onBack = {},
                )
            }
        }

        compose.onNodeWithText("Create your Friends identity").assertIsDisplayed()
        compose.onNodeWithText("Create profile").assertIsNotEnabled()
        compose.onNodeWithText("Accept Terms and Privacy").assertIsDisplayed()
    }
}

private fun authenticatedSession() = AuthSessionState.Authenticated(
    AuthIdentity(AuthProviderType.Google, "Dana Google", "dana@example.test", null, true),
)

private fun readyAccount() = Account(
    id = AccountId("account-a"),
    state = AccountState.Active,
    profile = Profile(
        ownerAccountId = AccountId("account-a"),
        username = requireNotNull(Username.parse("dana_user")),
        displayName = "Dana Server",
        version = ProfileVersion(1),
        avatar = ProfileAvatar(AvatarState.None, false, 0),
        updatedAt = "2026-08-02T00:00:00Z",
    ),
)

private val testLegal = object : LegalAcceptanceRepository {
    override val termsUrl = "https://example.test/terms"
    override val privacyUrl = "https://example.test/privacy"
    override val termsVersion = "terms-v1"
    override val privacyVersion = "privacy-v1"
}
