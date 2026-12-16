package com.dps.setry.core.push.impl

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.dps.setry.core.push.api.PushExtras
import com.dps.setry.core.push.api.PushTokenProvider
import com.dps.setry.core.push.api.PushTokenSink
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.tasks.await

const val PAYMENTS_CHANNEL_ID = "payments"

class FirebasePushTokenProvider : PushTokenProvider {
    override suspend fun token(): String? = runCatching {
        FirebaseMessaging.getInstance().apply { isAutoInitEnabled = true }.token.await()
    }.getOrNull()?.takeIf { it.isNotBlank() }

    override suspend fun deleteToken() {
        runCatching {
            FirebaseMessaging.getInstance().apply { isAutoInitEnabled = false }.deleteToken().await()
        }
    }
}

/** Creates the notification channel; safe to call on every start. */
fun createPushChannels(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val channel = NotificationChannel(
        PAYMENTS_CHANNEL_ID,
        context.getString(R.string.push_channel_payments),
        NotificationManager.IMPORTANCE_DEFAULT,
    ).apply { description = context.getString(R.string.push_channel_payments_description) }
    context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
}

/**
 * FCM shows notification messages itself while the app is in the background. In the
 * foreground it hands them here, and this shows the same notification.
 */
class SetryMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        (applicationContext as? PushTokenSink)?.onNewPushToken(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val notification = message.notification ?: return
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted) return
        createPushChannels(this)
        val open = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            message.data[PushExtras.FRIEND_USER_ID]?.let { putExtra(PushExtras.FRIEND_USER_ID, it) }
        }
        val pending = open?.let {
            PendingIntent.getActivity(
                this,
                message.messageId?.hashCode() ?: 0,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        val built = NotificationCompat.Builder(this, PAYMENTS_CHANNEL_ID)
            .setSmallIcon(applicationInfo.icon)
            .setContentTitle(notification.title)
            .setContentText(notification.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notification.body))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        runCatching {
            NotificationManagerCompat.from(this).notify(message.messageId?.hashCode() ?: 0, built)
        }
    }
}
