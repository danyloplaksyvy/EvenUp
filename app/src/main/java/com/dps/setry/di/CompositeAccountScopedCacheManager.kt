package com.dps.setry.di

import com.dps.setry.core.database.api.AccountScopedCacheManager
import com.dps.setry.data.social.api.SocialCacheLifecycle
import com.dps.setry.data.activity.api.ActivityCacheLifecycle

internal class CompositeAccountScopedCacheManager(
    private val accountCache: AccountScopedCacheManager,
    private val socialCache: SocialCacheLifecycle,
    private val activityCache: ActivityCacheLifecycle,
) : AccountScopedCacheManager {
    override suspend fun replaceActiveAccount(accountId: String) {
        accountCache.replaceActiveAccount(accountId)
        socialCache.replaceActiveAccount(accountId)
        activityCache.replaceActiveAccount(accountId)
    }

    override suspend fun lock() {
        accountCache.lock()
        socialCache.lock()
        activityCache.lock()
    }

    override suspend fun activeAccountId(): String? = accountCache.activeAccountId()

    override suspend fun lastAccountId(): String? = accountCache.lastAccountId()

    override suspend fun clearAccount(accountId: String) {
        accountCache.clearAccount(accountId)
        socialCache.clearAccount(accountId)
        activityCache.clearAccount(accountId)
    }
}
