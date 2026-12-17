package com.dps.setry.push

import android.content.Context
import com.dps.setry.core.push.api.PushNotificationSwitch
import com.dps.setry.core.push.api.PushTokenProvider
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.balance.api.PushDeviceRepository
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.balance.api.BalanceResult
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the push registration should do for a session state. */
internal sealed interface PushRegistrationStep {
    data class Register(val accountId: String) : PushRegistrationStep
    data object Unregister : PushRegistrationStep
    data object Wait : PushRegistrationStep
}

internal fun pushRegistrationStep(session: AccountSessionState): PushRegistrationStep = when (session) {
    is AccountSessionState.Ready -> PushRegistrationStep.Register(session.account.id.value)
    AccountSessionState.SignedOut,
    AccountSessionState.GoogleOnly,
    is AccountSessionState.DeletionPending,
    -> PushRegistrationStep.Unregister
    // Offline, resolving or failing: keep whatever is registered and try again later.
    else -> PushRegistrationStep.Wait
}

/**
 * Keeps this device's FCM token registered with the signed-in Setry account. Signing out
 * deletes the token, so nothing reaches the device for the old account; the server forgets
 * the stale token the next time FCM reports it unregistered.
 */
class PushRegistrationCoordinator(
    private val context: Context,
    private val accounts: AccountRepository,
    private val devices: PushDeviceRepository,
    private val tokens: PushTokenProvider,
) : PushNotificationSwitch {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()
    private val preferences by lazy { context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }

    @Volatile
    private var signedInAccount: String? = null

    private val enabled by lazy { MutableStateFlow(preferences.getBoolean(KEY_ENABLED, true)) }

    override fun observeEnabled(): Flow<Boolean> = enabled

    override suspend fun setEnabled(enabled: Boolean) {
        if (this.enabled.value == enabled) return
        this.enabled.value = enabled
        preferences.edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (enabled) register(tokens.token()) else unregister()
    }

    fun start() {
        scope.launch {
            accounts.observeSession()
                .map(::pushRegistrationStep)
                .distinctUntilChanged()
                .collect { step ->
                    when (step) {
                        is PushRegistrationStep.Register -> {
                            signedInAccount = step.accountId
                            register(tokens.token())
                        }
                        PushRegistrationStep.Unregister -> {
                            signedInAccount = null
                            unregister()
                        }
                        PushRegistrationStep.Wait -> Unit
                    }
                }
        }
    }

    /** FCM rotated the token: register the new one if someone is signed in. */
    fun onNewToken(token: String) {
        if (signedInAccount == null) return
        scope.launch { register(token) }
    }

    private suspend fun register(token: String?) = mutex.withLock {
        val account = signedInAccount ?: return@withLock
        if (token == null || !enabled.value) return@withLock
        if (devices.register(deviceId(), token) is BalanceResult.Success) {
            preferences.edit().putString(KEY_REGISTERED_ACCOUNT, account).apply()
        }
    }

    private suspend fun unregister() = mutex.withLock {
        // Only a device that was registered has a token worth deleting.
        if (preferences.getString(KEY_REGISTERED_ACCOUNT, null) == null) return@withLock
        tokens.deleteToken()
        preferences.edit().remove(KEY_REGISTERED_ACCOUNT).apply()
    }

    private fun deviceId(): String = preferences.getString(KEY_DEVICE_ID, null)
        ?: UUID.randomUUID().toString().also { preferences.edit().putString(KEY_DEVICE_ID, it).apply() }

    private companion object {
        const val PREFERENCES = "setry_push"
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_REGISTERED_ACCOUNT = "registered_account"
        const val KEY_ENABLED = "notifications_enabled"
    }
}
