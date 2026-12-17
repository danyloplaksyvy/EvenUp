package com.dps.setry.feature.friends.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object FriendsDestination : NavKey

@Serializable
data object FriendRequestsDestination : NavKey

@Serializable
data object FriendInviteShareDestination : NavKey

@Serializable
data class FriendProfileDestination(val userId: String) : NavKey

/** The invite token is intentionally kept out of navigation state and logs. */
@Serializable
data class FriendInvitationDestination(val launchId: Long) : NavKey

@Serializable
data object BlockedUsersDestination : NavKey

/** Finding Setry friends from the device's contacts (opt-in, hashed). */
@Serializable
data object FindFriendsFromContactsDestination : NavKey
