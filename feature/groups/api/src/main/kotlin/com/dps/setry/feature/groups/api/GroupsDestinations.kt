package com.dps.setry.feature.groups.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object GroupsDestination : NavKey

/** New group (Figma ui v2 › 16). */
@Serializable
data object NewGroupDestination : NavKey

/** One group's expenses and balances (Figma ui v2 › 17, 18). */
@Serializable
data class GroupDestination(val groupId: String) : NavKey
