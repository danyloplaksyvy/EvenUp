package com.dps.setry.feature.account.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dps.setry.core.push.api.PushNotificationSwitch
import com.dps.setry.data.account.api.ProfileRepository
import com.dps.setry.data.expenseinput.api.AiExpensePreferencesRepository
import com.dps.setry.domain.account.api.Profile
import com.dps.setry.domain.balance.api.resolveDisplayCurrency
import java.util.Locale
import com.dps.setry.core.datastore.api.AppearanceSettings
import com.dps.setry.domain.entitlement.api.FeatureAccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class ProfileSettingsUiState(
    val notificationsEnabled: Boolean = true,
    val currency: String = "",
    val savingCharacter: Boolean = false,
    val characterFailed: Boolean = false,
    /** The dark theme is showing (Phase 7f). */
    val darkTheme: Boolean = false,
    /** Dark needs PRO first, so the Appearance sheet marks it with the PRO pill. */
    val darkNeedsPro: Boolean = false,
)

/** Profile's device settings (notifications, currency) and the picked character. */
internal class ProfileSettingsViewModel(
    private val profiles: ProfileRepository,
    private val notifications: PushNotificationSwitch,
    private val preferences: AiExpensePreferencesRepository,
    private val appearance: AppearanceSettings? = null,
    darkAccess: Flow<FeatureAccess> = flowOf(FeatureAccess.Unlimited),
    private val locale: () -> Locale = Locale::getDefault,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ProfileSettingsUiState())
    val state: StateFlow<ProfileSettingsUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            val currency = resolveDisplayCurrency(preferences.getDefaultCurrency(), locale())
            mutableState.update { it.copy(currency = currency) }
        }
        if (appearance != null) {
            viewModelScope.launch {
                combine(appearance.observeDarkChosen(), darkAccess) { chosen, access ->
                    val needsPro = access is FeatureAccess.NeedsPro
                    (chosen && !needsPro) to needsPro
                }.collect { (dark, needsPro) ->
                    mutableState.update { it.copy(darkTheme = dark, darkNeedsPro = needsPro) }
                }
            }
        }
        viewModelScope.launch {
            notifications.observeEnabled().collect { enabled ->
                mutableState.update { it.copy(notificationsEnabled = enabled) }
            }
        }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { notifications.setEnabled(enabled) }
    }

    fun setCurrency(code: String) {
        mutableState.update { it.copy(currency = code) }
        viewModelScope.launch { preferences.setDefaultCurrency(code) }
    }

    /** Dark is a PRO benefit: without PRO, [onNeedsPro] opens the PRO screen instead. */
    fun setDarkTheme(dark: Boolean, onNeedsPro: () -> Unit) {
        if (dark && state.value.darkNeedsPro) {
            onNeedsPro()
            return
        }
        mutableState.update { it.copy(darkTheme = dark) }
        viewModelScope.launch { appearance?.setDarkChosen(dark) }
    }

    /** Saves the picked character; the profile on screen follows the account session. */
    fun pickCharacter(key: String, onSaved: (Profile) -> Unit) {
        if (state.value.savingCharacter) return
        mutableState.update { it.copy(savingCharacter = true, characterFailed = false) }
        viewModelScope.launch {
            val saved = runCatching { profiles.updateCharacter(key) }.getOrNull()
            mutableState.update { it.copy(savingCharacter = false, characterFailed = saved == null) }
            if (saved != null) onSaved(saved)
        }
    }

    companion object {
        /** Currencies offered on Profile: the current one first, then common ones. */
        fun currencyOptions(current: String): List<String> = (listOf(current) + COMMON_CURRENCIES).distinct()

        private val COMMON_CURRENCIES = listOf(
            "USD", "EUR", "GBP", "UAH", "PLN", "CZK", "CHF", "SEK", "NOK", "DKK", "CAD", "AUD", "JPY", "INR", "TRY",
        )

        fun factory(
            profiles: ProfileRepository,
            notifications: PushNotificationSwitch,
            preferences: AiExpensePreferencesRepository,
            appearance: AppearanceSettings,
            darkAccess: Flow<FeatureAccess>,
        ) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ProfileSettingsViewModel(profiles, notifications, preferences, appearance, darkAccess) as T
        }
    }
}
