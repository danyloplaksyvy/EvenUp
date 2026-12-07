package com.dps.setry.data.social.impl

import android.content.Context
import android.net.Uri
import com.android.installreferrer.api.InstallReferrerClient
import com.android.installreferrer.api.InstallReferrerStateListener
import com.dps.setry.core.datastore.api.StringDataStore
import com.dps.setry.data.social.api.FriendInviteInstallReferrer
import com.dps.setry.data.social.api.PendingExpenseFriendSelection
import com.dps.setry.data.social.api.PendingFriendInviteRepository
import com.dps.setry.core.model.UserId
import com.dps.setry.domain.social.api.InviteToken
import com.dps.setry.domain.social.api.parseSetryInvitationUrl
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class InMemoryPendingExpenseFriendSelection : PendingExpenseFriendSelection {
    private val mutex = Mutex()
    private var selected: UserId? = null

    override suspend fun select(userId: UserId) = mutex.withLock {
        selected = userId
    }

    override suspend fun consume(): UserId? = mutex.withLock {
        selected.also { selected = null }
    }

    override suspend fun clear() = mutex.withLock {
        selected = null
    }
}

class DataStorePendingFriendInviteRepository(
    private val store: StringDataStore,
) : PendingFriendInviteRepository {
    override suspend fun get(): InviteToken? = InviteToken.parse(store.read(TOKEN_KEY))

    override suspend fun save(token: InviteToken) {
        store.write(TOKEN_KEY, token.value)
    }

    override suspend fun clear() {
        store.remove(TOKEN_KEY)
    }

    override suspend fun wasInstallReferrerChecked(): Boolean = store.read(REFERRER_CHECKED_KEY) == "true"

    override suspend fun markInstallReferrerChecked() {
        store.write(REFERRER_CHECKED_KEY, "true")
    }

    private companion object {
        const val TOKEN_KEY = "setry_pending_friend_invite"
        const val REFERRER_CHECKED_KEY = "setry_friend_invite_referrer_checked"
    }
}

class PlayFriendInviteInstallReferrer(
    context: Context,
    private val pending: PendingFriendInviteRepository,
) : FriendInviteInstallReferrer {
    private val applicationContext = context.applicationContext

    override suspend fun restoreToken(): InviteToken? {
        if (pending.wasInstallReferrerChecked()) return null
        return suspendCancellableCoroutine { continuation ->
            val client = InstallReferrerClient.newBuilder(applicationContext).build()
            var completed = false

            fun finish(token: InviteToken?, terminal: Boolean) {
                if (completed) return
                completed = true
                client.endConnection()
                if (continuation.isActive) continuation.resume(token to terminal)
            }

            continuation.invokeOnCancellation { client.endConnection() }
            client.startConnection(object : InstallReferrerStateListener {
                override fun onInstallReferrerSetupFinished(responseCode: Int) {
                    when (responseCode) {
                        InstallReferrerClient.InstallReferrerResponse.OK -> {
                            val token = runCatching {
                                parseInstallReferrer(client.installReferrer.installReferrer)
                            }.getOrNull()
                            finish(token, terminal = true)
                        }
                        InstallReferrerClient.InstallReferrerResponse.SERVICE_UNAVAILABLE ->
                            finish(null, terminal = false)
                        else -> finish(null, terminal = true)
                    }
                }

                override fun onInstallReferrerServiceDisconnected() = Unit
            })
        }.let { (token, terminal) ->
            if (terminal) pending.markInstallReferrerChecked()
            token
        }
    }
}

internal fun parseInstallReferrer(value: String): InviteToken? {
    val query = Uri.parse("https://setry.app/?$value")
    sequenceOf("invite_token", "token")
        .mapNotNull(query::getQueryParameter)
        .mapNotNull(InviteToken::parse)
        .firstOrNull()
        ?.let { return it }

    val nestedLink = sequenceOf("link", "url", "deep_link")
        .mapNotNull(query::getQueryParameter)
        .firstOrNull()
        ?: return null
    return parseSetryInvitationUrl(nestedLink)
}
