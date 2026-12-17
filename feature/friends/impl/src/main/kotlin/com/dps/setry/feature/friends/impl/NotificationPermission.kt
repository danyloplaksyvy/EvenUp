package com.dps.setry.feature.friends.impl

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext

/**
 * Returns an action that asks for the notifications permission (Android 13+) only when it is
 * missing. Used in context: when the user records a payment or sends a reminder, so they hear
 * the friend's reply. Android itself stops asking after the user declines twice.
 */
@Composable
internal fun rememberNotificationPermissionRequest(): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return {
        val needed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needed) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

/**
 * Asks once, automatically, when [moneyOwedToYou] first becomes true: someone who is only paid back
 * never records a payment or sends a reminder, yet needs to hear "John paid you". It is shown at
 * most once per install from here; the actions above can still ask again in context.
 */
@Composable
internal fun AskForNotificationsWhenOwed(moneyOwedToYou: Boolean) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(moneyOwedToYou) {
        if (!moneyOwedToYou || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@LaunchedEffect
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            return@LaunchedEffect
        }
        val prefs = context.getSharedPreferences(NOTIFICATION_PROMPT_PREFS, android.content.Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_ASKED_WHEN_OWED, false)) return@LaunchedEffect
        prefs.edit().putBoolean(KEY_ASKED_WHEN_OWED, true).apply()
        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

private const val NOTIFICATION_PROMPT_PREFS = "setry_notification_prompt"
private const val KEY_ASKED_WHEN_OWED = "asked_when_owed"
