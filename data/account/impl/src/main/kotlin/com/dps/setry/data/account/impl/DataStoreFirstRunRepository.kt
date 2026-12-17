package com.dps.setry.data.account.impl

import com.dps.setry.core.datastore.api.StringDataStore
import com.dps.setry.data.account.api.FirstRunRepository

class DataStoreFirstRunRepository(private val store: StringDataStore) : FirstRunRepository {
    override suspend fun isSeen(): Boolean = store.read(KEY) == SEEN

    override suspend fun markSeen() = store.write(KEY, SEEN)

    private companion object {
        const val KEY = "first_run_seen"
        const val SEEN = "1"
    }
}
