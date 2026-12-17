package com.dps.setry.domain.social.api

import com.dps.setry.core.model.UserId
import com.dps.setry.domain.account.api.Username

enum class RelationshipState {
    SELF,
    NONE,
    FRIEND,
    INCOMING_PENDING,
    OUTGOING_PENDING,
    BLOCKED,
}

data class PublicUserProfile(
    val userId: UserId,
    val username: Username,
    val displayName: String,
    val avatarUrl: String?,
    val relationshipState: RelationshipState,
    /** Present only when the signed-in viewer is authorized to mutate this pending request. */
    val pendingRequestId: FriendRequestId? = null,
) {
    init {
        require(displayName.isNotBlank()) { "Public display name must not be blank." }
    }
}

data class Friend(
    val profile: PublicUserProfile,
    val friendshipCreatedAtEpochMillis: Long,
    val lastUsedAtEpochMillis: Long?,
)

enum class FriendRequestDirection {
    INCOMING,
    OUTGOING,
}

@JvmInline
value class FriendRequestId(val value: String) {
    init {
        require(value.isNotBlank()) { "Friend request ID must not be blank." }
    }
}

data class FriendRequest(
    val id: FriendRequestId,
    val direction: FriendRequestDirection,
    val profile: PublicUserProfile,
    val createdAtEpochMillis: Long,
    val expiresAtEpochMillis: Long,
)

@JvmInline
value class InviteToken(val value: String) {
    init {
        require(value.isNotBlank()) { "Invite token must not be blank." }
    }

    companion object {
        private val Pattern = Regex("^[A-Za-z0-9_-]{43}$")

        fun parse(value: String?): InviteToken? = value
            ?.takeIf(Pattern::matches)
            ?.let(::InviteToken)
    }
}

private val InvitationHosts = setOf(
    "setry.app",
    "setry-worker.danyaplaksyvy.workers.dev",
)

fun parseSetryInvitationUrl(
    value: String?,
    allowedHosts: Set<String> = InvitationHosts,
): InviteToken? {
    val uri = runCatching { value?.let(java.net.URI::create) }.getOrNull() ?: return null
    if (uri.scheme != "https" || uri.host !in allowedHosts || uri.port != -1 || uri.userInfo != null) return null
    val segments = uri.path.split('/').filter(String::isNotEmpty)
    if (segments.size != 2 || segments[0] != "i") return null
    return InviteToken.parse(segments[1])
}

enum class SocialAnalyticsOutcome {
    SUCCESS,
    OFFLINE,
    RATE_LIMITED,
    COOLDOWN,
    LIMIT_REACHED,
    UNAVAILABLE,
    CANCELLED,
    ERROR,
}

enum class SocialAnalyticsEventName(val wireName: String) {
    FRIENDS_SCREEN_OPENED("friends_screen_opened"),
    REQUESTS_SCREEN_OPENED("requests_screen_opened"),
    FRIEND_SEARCH_STARTED("friend_search_started"),
    FRIEND_SEARCH_RESULT("friend_search_result"),
    FRIEND_SEARCH_NO_RESULT("friend_search_no_result"),
    FRIEND_REQUEST_SENT("friend_request_sent"),
    FRIEND_REQUEST_ACCEPTED("friend_request_accepted"),
    FRIEND_REQUEST_DECLINED("friend_request_declined"),
    FRIEND_REQUEST_CANCELLED("friend_request_cancelled"),
    FRIEND_REMOVED("friend_removed"),
    USER_BLOCKED("user_blocked"),
    USER_UNBLOCKED("user_unblocked"),
    INVITE_CREATED("invite_created"),
    INVITE_SHARED("invite_shared"),
    INVITE_OPENED("invite_opened"),
    INVITE_ACCEPTED("invite_accepted"),
    INVITE_DECLINED("invite_declined"),
    FRIEND_SELECTED_FOR_EXPENSE("friend_selected_for_expense"),
    GUEST_SELECTED_FOR_EXPENSE("guest_selected_for_expense"),
}

data class SocialAnalyticsEvent(
    val name: SocialAnalyticsEventName,
    val outcome: SocialAnalyticsOutcome? = null,
)

fun interface SocialAnalytics {
    fun record(event: SocialAnalyticsEvent)
}

data class FriendInvite(
    val token: InviteToken,
    val inviteUrl: String,
    val expiresAtEpochMillis: Long,
)

data class ResolvedFriendInvite(
    val inviter: PublicUserProfile,
    val expiresAtEpochMillis: Long,
)

data class BlockedUser(
    val profile: PublicUserProfile,
    val blockedAtEpochMillis: Long,
)

data class SocialPage<T>(
    val items: List<T>,
    val nextCursor: String?,
)

data class FriendRequestPage(
    val page: SocialPage<FriendRequest>,
    val pendingIncomingCount: Int,
)

sealed interface SocialFailure {
    data object Offline : SocialFailure
    data object AuthenticationRequired : SocialFailure
    data object ActivationRequired : SocialFailure
    data object NotFound : SocialFailure
    data object InvalidInput : SocialFailure
    data object RequestCooldown : SocialFailure
    data object FriendLimitReached : SocialFailure
    data object InviteUnavailable : SocialFailure
    /** The invite exists, but its one-time raw link was already returned and cannot be recovered. */
    data object InviteLinkAlreadyCreated : SocialFailure
    data object Conflict : SocialFailure
    data object DependencyUnavailable : SocialFailure
    data class RateLimited(val retryAfterSeconds: Long?) : SocialFailure
    data object Unknown : SocialFailure
}

sealed interface SocialResult<out T> {
    data class Success<T>(val value: T) : SocialResult<T>
    data class Failure(val reason: SocialFailure) : SocialResult<Nothing>
}
