package com.dps.setry.feature.account.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
enum class AuthenticationReason {
    AiDescription,
    AiClarification,
    ReceiptScan,
    Friends,
    FriendInvite,
}

@Serializable
data class ContextualGoogleSignInDestination(
    val reason: AuthenticationReason,
) : NavKey

@Serializable
data object AccountDestination : NavKey

@Serializable
enum class AccountActivationReason {
    Friends,
    Account,
}

@Serializable
data class AccountSetupDestination(
    val reason: AccountActivationReason = AccountActivationReason.Account,
    /** True when the person just saw the terms line on Log in or sign up (Figma 07 has none). */
    val termsShown: Boolean = false,
) : NavKey

@Serializable
data object EditAccountProfileDestination : NavKey

@Serializable
data object DeleteAccountDestination : NavKey

/** The three onboarding scenes of the first run (Figma 02–04). */
@Serializable
data object OnboardingDestination : NavKey

/** Log in or sign up (Figma 05). */
@Serializable
data object SignUpDestination : NavKey

/** Check your email (Figma 06 and 06b): enter the 6-digit code sent to [email]. */
@Serializable
data class EmailCodeDestination(
    val email: String,
    val resendAfterSeconds: Int,
) : NavKey
