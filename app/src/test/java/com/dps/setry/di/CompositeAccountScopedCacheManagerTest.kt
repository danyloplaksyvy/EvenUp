package com.dps.setry.di

import com.dps.setry.core.database.api.AccountScopedCacheManager
import com.dps.setry.data.social.api.SocialCacheLifecycle
import com.dps.setry.data.activity.api.ActivityCacheLifecycle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CompositeAccountScopedCacheManagerTest {
    @Test
    fun `account switch clears the previous social owner`() = runBlocking {
        val account = FakeAccountCache()
        val social = FakeSocialCache()
        val manager = CompositeAccountScopedCacheManager(account, social, FakeActivityCache())

        manager.replaceActiveAccount("account-a")
        manager.replaceActiveAccount("account-b")

        assertEquals(listOf("account-a", "account-b"), social.activations)
        assertEquals(listOf("account-a"), social.clearedOwners)
        assertEquals("account-b", manager.activeAccountId())
    }

    @Test
    fun `sign out locks and clears social cache`() = runBlocking {
        val account = FakeAccountCache()
        val social = FakeSocialCache()
        val manager = CompositeAccountScopedCacheManager(account, social, FakeActivityCache())
        manager.replaceActiveAccount("account-a")

        manager.lock()

        assertNull(social.activeAccountId())
        assertEquals(listOf("account-a"), social.clearedOwners)
    }

    private class FakeAccountCache : AccountScopedCacheManager {
        private var active: String? = null
        private var last: String? = null

        override suspend fun replaceActiveAccount(accountId: String) {
            active = accountId
            last = accountId
        }

        override suspend fun lock() {
            active = null
        }

        override suspend fun activeAccountId(): String? = active
        override suspend fun lastAccountId(): String? = last
        override suspend fun clearAccount(accountId: String) {
            if (active == accountId) active = null
            if (last == accountId) last = null
        }
    }

    private class FakeSocialCache : SocialCacheLifecycle {
        val activations = mutableListOf<String>()
        val clearedOwners = mutableListOf<String>()
        private var active: String? = null
        private var last: String? = null

        override suspend fun replaceActiveAccount(accountId: String) {
            if (last != null && last != accountId) clearedOwners += requireNotNull(last)
            activations += accountId
            active = accountId
            last = accountId
        }

        override suspend fun lock() {
            last?.let(clearedOwners::add)
            active = null
            last = null
        }

        override suspend fun activeAccountId(): String? = active
        override suspend fun lastAccountId(): String? = last
        override suspend fun clearAccount(accountId: String) {
            clearedOwners += accountId
            if (active == accountId) active = null
            if (last == accountId) last = null
        }
    }

    private class FakeActivityCache : ActivityCacheLifecycle {
        override suspend fun replaceActiveAccount(accountId: String) = Unit
        override suspend fun lock() = Unit
        override suspend fun clearAccount(accountId: String) = Unit
    }
}
