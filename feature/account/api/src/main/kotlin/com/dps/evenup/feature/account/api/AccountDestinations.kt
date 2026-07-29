package com.dps.evenup.feature.account.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
enum class AuthenticationReason {
    AiDescription,
    AiClarification,
    ReceiptScan,
}

@Serializable
data class ContextualGoogleSignInDestination(
    val reason: AuthenticationReason,
) : NavKey

@Serializable
data object AccountDestination : NavKey
