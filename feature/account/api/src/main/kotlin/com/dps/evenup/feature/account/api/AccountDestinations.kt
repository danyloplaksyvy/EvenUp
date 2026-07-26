package com.dps.evenup.feature.account.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data class AuthenticationDestination(
    val reason: String,
) : NavKey

@Serializable
data object AuthenticationStatusDestination : NavKey
