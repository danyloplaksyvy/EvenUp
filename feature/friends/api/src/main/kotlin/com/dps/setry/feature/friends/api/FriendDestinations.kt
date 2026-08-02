package com.dps.setry.feature.friends.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object FriendsDestination : NavKey

@Serializable
data object FriendRequestsDestination : NavKey

@Serializable
data class FriendProfileDestination(val userId: String) : NavKey

/** The invite token is intentionally kept out of navigation state and logs. */
@Serializable
data object FriendInvitationDestination : NavKey

@Serializable
data object BlockedUsersDestination : NavKey
