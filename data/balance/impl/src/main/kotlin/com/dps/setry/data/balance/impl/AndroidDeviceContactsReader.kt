package com.dps.setry.data.balance.impl

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import com.dps.setry.data.balance.api.DeviceContactsReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads only email addresses, never names or phone numbers. The addresses stay in memory: the
 * caller hashes them on the device and sends only the hashes.
 */
class AndroidDeviceContactsReader(private val context: Context) : DeviceContactsReader {
    override suspend fun emails(): List<String> = withContext(Dispatchers.IO) {
        val granted = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return@withContext emptyList()
        val projection = arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS)
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                projection,
                null,
                null,
                null,
            )?.use { cursor ->
                val column = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.ADDRESS)
                buildList {
                    while (cursor.moveToNext()) cursor.getString(column)?.let(::add)
                }
            }.orEmpty()
        }.getOrDefault(emptyList())
    }
}
