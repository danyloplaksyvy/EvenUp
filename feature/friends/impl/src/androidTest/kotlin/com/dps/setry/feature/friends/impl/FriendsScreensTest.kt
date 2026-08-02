package com.dps.setry.feature.friends.impl

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.dps.setry.core.model.UserId
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.domain.account.api.Username
import com.dps.setry.domain.social.api.BlockedUser
import com.dps.setry.domain.social.api.Friend
import com.dps.setry.domain.social.api.FriendRequest
import com.dps.setry.domain.social.api.FriendRequestDirection
import com.dps.setry.domain.social.api.FriendRequestId
import com.dps.setry.domain.social.api.PublicUserProfile
import com.dps.setry.domain.social.api.RelationshipState
import com.dps.setry.domain.social.api.ResolvedFriendInvite
import com.dps.setry.domain.social.api.SocialFailure
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals

class FriendsScreensTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun friendsEmptyAndOfflineStatesRemainReadable() {
        compose.setContent {
            SetryTheme {
                FriendsScreen(
                    state = FriendsUiState(isOffline = true),
                    onQueryChange = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onFriend = {},
                    onSendRequest = {},
                    onCreateInvite = {},
                    onShareInvite = {},
                    onInviteShared = {},
                    onClearInvite = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("Offline — showing saved friends. Remote search and changes are unavailable.")
            .assertIsDisplayed()
        compose.onNodeWithText("No friends yet").assertIsDisplayed()
    }

    @Test
    fun invalidInvitationUsesGenericNonEnumeratingCopy() {
        compose.setContent {
            SetryTheme {
                FriendInvitationScreen(
                    state = InvitationUiState.Unavailable(SocialFailure.InviteUnavailable),
                    onSignIn = {},
                    onSetUpProfile = {},
                    onAccept = {},
                    onDecline = {},
                    onRetry = {},
                    onDone = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("Invitation unavailable").assertIsDisplayed()
        compose.onNodeWithText("This invitation is invalid, expired, or has already been used.")
            .assertIsDisplayed()
    }

    @Test
    fun requestsExposeExactIncomingCount() {
        compose.setContent {
            SetryTheme {
                FriendRequestsScreen(
                    state = RequestsUiState(incomingCount = 7),
                    onRefresh = {},
                    onAccept = {},
                    onDecline = {},
                    onCancel = {},
                    onLoadMore = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("7 pending incoming requests").assertIsDisplayed()
        compose.onNodeWithText("No incoming requests").assertIsDisplayed()
    }

    @Test
    fun friendsContentHasExplicitTalkBackIdentity() {
        compose.setContent {
            SetryTheme {
                FriendsScreen(
                    state = FriendsUiState(localFriends = listOf(friend())),
                    onQueryChange = {}, onRefresh = {}, onLoadMore = {}, onFriend = {},
                    onSendRequest = {}, onCreateInvite = {}, onShareInvite = {},
                    onInviteShared = {}, onClearInvite = {}, onBack = {},
                )
            }
        }

        compose.onNodeWithContentDescription("Alice, @alice").assertIsDisplayed()
    }

    @Test
    fun offlineRequestMutationsAreDisabled() {
        compose.setContent {
            SetryTheme {
                FriendRequestsScreen(
                    state = RequestsUiState(
                        incoming = listOf(request(FriendRequestDirection.INCOMING)),
                        isOffline = true,
                    ),
                    onRefresh = {}, onAccept = {}, onDecline = {}, onCancel = {},
                    onLoadMore = {}, onBack = {},
                )
            }
        }

        compose.onNodeWithText("Accept").assertIsNotEnabled()
        compose.onNodeWithText("Decline").assertIsNotEnabled()
    }

    @Test
    fun requestActionsExposeAcceptDeclineAndCancel() {
        var accepted = 0
        var declined = 0
        var cancelled = 0
        compose.setContent {
            SetryTheme {
                FriendRequestsScreen(
                    state = RequestsUiState(
                        incoming = listOf(request(FriendRequestDirection.INCOMING)),
                        outgoing = listOf(request(FriendRequestDirection.OUTGOING)),
                        incomingCount = 1,
                    ),
                    onRefresh = {}, onAccept = { accepted++ }, onDecline = { declined++ },
                    onCancel = { cancelled++ }, onLoadMore = {}, onBack = {},
                )
            }
        }

        compose.onNodeWithText("Accept").performClick()
        compose.onNodeWithText("Decline").performClick()
        compose.onNodeWithText("Sent").performClick()
        compose.onNodeWithText("Cancel request").performClick()
        assertEquals(1, accepted)
        assertEquals(1, declined)
        assertEquals(1, cancelled)
    }

    @Test
    fun profileRequiresRemoveAndBlockConfirmation() {
        var removed = 0
        var blocked = 0
        compose.setContent {
            SetryTheme {
                FriendProfileScreen(
                    state = FriendProfileUiState(friend = friend()),
                    onRemove = { removed++ },
                    onBlock = { blocked++ },
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("Remove friend").performClick()
        compose.onNodeWithText("Remove this friend?").assertIsDisplayed()
        compose.onNodeWithText("Confirm").performClick()
        compose.onNodeWithText("Block user").performClick()
        compose.onNodeWithText("Block this user?").assertIsDisplayed()
        compose.onNodeWithText("Confirm").performClick()
        assertEquals(1, removed)
        assertEquals(1, blocked)
    }

    @Test
    fun blockedUsersActionRemainsExplicit() {
        var unblocked = 0
        compose.setContent {
            SetryTheme {
                BlockedUsersScreen(
                    state = BlockedUsersUiState(users = listOf(blockedUser())),
                    onRefresh = {}, onUnblock = { unblocked++ }, onLoadMore = {}, onBack = {},
                )
            }
        }
        compose.onNodeWithText("Unblock").performClick()
        assertEquals(1, unblocked)
    }

    @Test
    fun invitationActionsRemainExplicit() {
        var accepted = 0
        var declined = 0
        compose.setContent {
            SetryTheme {
                FriendInvitationScreen(
                    state = InvitationUiState.Ready(ResolvedFriendInvite(profile(), Long.MAX_VALUE)),
                    onSignIn = {}, onSetUpProfile = {}, onAccept = { accepted++ },
                    onDecline = { declined++ }, onRetry = {}, onDone = {}, onBack = {},
                )
            }
        }
        compose.onNodeWithText("Accept invitation").performClick()
        compose.onNodeWithText("Decline").performClick()
        assertEquals(1, accepted)
        assertEquals(1, declined)
    }

    @Test
    fun invitationActionsRemainVisibleAtLargeFontScale() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 2f)) {
                SetryTheme {
                    FriendInvitationScreen(
                        state = InvitationUiState.Ready(ResolvedFriendInvite(profile(), Long.MAX_VALUE)),
                        onSignIn = {}, onSetUpProfile = {}, onAccept = {}, onDecline = {},
                        onRetry = {}, onDone = {}, onBack = {},
                    )
                }
            }
        }

        compose.onNodeWithText("Accept invitation").assertIsDisplayed()
        compose.onNodeWithText("Decline").assertIsDisplayed()
    }

    private fun profile() = PublicUserProfile(
        userId = UserId("alice-user"),
        username = requireNotNull(Username.parse("alice")),
        displayName = "Alice",
        avatarUrl = null,
        relationshipState = RelationshipState.FRIEND,
    )

    private fun friend() = Friend(profile(), 1L, null)

    private fun request(direction: FriendRequestDirection) = FriendRequest(
        id = FriendRequestId("request-${direction.name}"),
        direction = direction,
        profile = profile(),
        createdAtEpochMillis = 1L,
        expiresAtEpochMillis = Long.MAX_VALUE,
    )

    private fun blockedUser() = BlockedUser(
        profile = profile().copy(relationshipState = RelationshipState.BLOCKED),
        blockedAtEpochMillis = 1L,
    )
}
