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
) : NavKey

@Serializable
data object EditAccountProfileDestination : NavKey

@Serializable
data object DeleteAccountDestination : NavKey
