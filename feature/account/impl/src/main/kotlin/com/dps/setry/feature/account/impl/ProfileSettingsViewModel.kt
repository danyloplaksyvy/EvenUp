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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class ProfileSettingsUiState(
    val notificationsEnabled: Boolean = true,
    val currency: String = "",
    val savingCharacter: Boolean = false,
    val characterFailed: Boolean = false,
)

/** Profile's device settings (notifications, currency) and the picked character. */
internal class ProfileSettingsViewModel(
    private val profiles: ProfileRepository,
    private val notifications: PushNotificationSwitch,
    private val preferences: AiExpensePreferencesRepository,
    private val locale: () -> Locale = Locale::getDefault,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ProfileSettingsUiState())
    val state: StateFlow<ProfileSettingsUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            val currency = resolveDisplayCurrency(preferences.getDefaultCurrency(), locale())
            mutableState.update { it.copy(currency = currency) }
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
        ) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ProfileSettingsViewModel(profiles, notifications, preferences) as T
        }
    }
}
