package com.dps.setry.data.social.impl

import com.dps.setry.core.datastore.api.StringDataStore
import com.dps.setry.domain.social.api.InviteToken
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingFriendInviteRepositoryTest {
    @Test
    fun `pending token persists only until terminal handling clears it`() = runBlocking {
        val repository = DataStorePendingFriendInviteRepository(InMemoryStringStore())
        val token = requireNotNull(InviteToken.parse("a".repeat(43)))

        assertNull(repository.get())
        repository.save(token)
        assertEquals(token, repository.get())
        assertFalse(repository.wasInstallReferrerChecked())
        repository.markInstallReferrerChecked()
        assertTrue(repository.wasInstallReferrerChecked())
        repository.clear()
        assertNull(repository.get())
    }
}

private class InMemoryStringStore : StringDataStore {
    private val values = mutableMapOf<String, String>()
    override suspend fun read(key: String): String? = values[key]
    override suspend fun write(key: String, value: String) { values[key] = value }
    override suspend fun remove(key: String) { values.remove(key) }
}
