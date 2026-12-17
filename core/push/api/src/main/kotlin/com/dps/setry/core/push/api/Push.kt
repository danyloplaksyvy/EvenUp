package com.dps.setry.core.push.api

import kotlinx.coroutines.flow.Flow

/** The device's push token from Firebase Cloud Messaging. */
interface PushTokenProvider {
    /** The current token, or null when push is unavailable on this device. */
    suspend fun token(): String?

    /** Invalidates the token so nothing reaches this device for the signed-out account. */
    suspend fun deleteToken()
}

/**
 * The Notifications switch on Profile. It belongs to this device only: off deletes the device's
 * push token so nothing arrives here, and on registers a fresh one for the signed-in account.
 */
interface PushNotificationSwitch {
    fun observeEnabled(): Flow<Boolean>
    suspend fun setEnabled(enabled: Boolean)
}

/**
 * Receives tokens that FCM rotates. The Application implements it, so the messaging service
 * needs no dependency injection of its own.
 */
interface PushTokenSink {
    fun onNewPushToken(token: String)
}

object PushExtras {
    /**
     * Intent extra (also the FCM data key) naming the friend a notification is about; the app
     * opens that friend's balance on tap.
     */
    const val FRIEND_USER_ID = "friendUserId"
}
