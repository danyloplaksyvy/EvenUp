package com.dps.setry.feature.subscription.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** The PRO screen (Figma ui v2 › 26). [reason] says what opened it, so the screen can say why. */
@Serializable
data class ProDestination(val reason: ProReason = ProReason.Browse) : NavKey

@Serializable
enum class ProReason { Browse, ReceiptScan, DescribeLimit, DarkTheme }
