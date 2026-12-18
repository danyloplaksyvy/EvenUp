package com.dps.setry.feature.account.impl

import com.dps.setry.core.datastore.api.AppearanceSettings
import com.dps.setry.core.push.api.PushNotificationSwitch
import com.dps.setry.data.account.api.ProfileRepository
import com.dps.setry.data.expenseinput.api.AiExpensePreferencesRepository
import com.dps.setry.domain.account.api.Profile
import com.dps.setry.domain.account.api.ProfileVersion
import com.dps.setry.domain.entitlement.api.FeatureAccess
import com.dps.setry.domain.entitlement.api.PaidFeature
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileSettingsViewModelTest {
    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private val pushSwitch = object : PushNotificationSwitch {
        val enabled = MutableStateFlow(true)
        override fun observeEnabled() = enabled
        override suspend fun setEnabled(enabled: Boolean) { this.enabled.value = enabled }
    }
    private val preferences = object : AiExpensePreferencesRepository {
        var currency: String? = null
        override suspend fun getPersonalName(): String? = null
        override suspend fun setPersonalName(name: String?) = Unit
        override suspend fun getDefaultCurrency(): String? = currency
        override suspend fun setDefaultCurrency(currency: String) { this.currency = currency }
    }
    private val profiles = object : ProfileRepository {
        override fun observeProfile() = flowOf<Profile?>(null)
        override suspend fun updateProfile(displayName: String, username: String, expectedVersion: ProfileVersion): Profile = error("unused")
        override suspend fun importGooglePhoto(): Profile = error("unused")
        override suspend fun removePhoto(): Profile = error("unused")
        override suspend fun updateCharacter(characterKey: String?): Profile = error("offline")
        override suspend fun isUsernameAvailable(username: String) = true
        override suspend fun loadAvatar(): ByteArray? = null
    }

    private fun model() = ProfileSettingsViewModel(profiles, pushSwitch, preferences, locale = { Locale.UK })

    @Test
    fun `currency starts from the saved one, else the locale, and a pick is saved`() {
        assertEquals("GBP", model().state.value.currency)
        preferences.currency = "USD"
        val model = model()
        assertEquals("USD", model.state.value.currency)
        model.setCurrency("EUR")
        assertEquals("EUR", model.state.value.currency)
        assertEquals("EUR", preferences.currency)
        assertEquals(listOf("EUR", "USD", "GBP"), ProfileSettingsViewModel.currencyOptions("EUR").take(3))
    }

    @Test
    fun `the notifications switch follows the device setting`() {
        val model = model()
        assertTrue(model.state.value.notificationsEnabled)
        model.setNotificationsEnabled(false)
        assertFalse(pushSwitch.enabled.value)
        assertFalse(model.state.value.notificationsEnabled)
    }

    @Test
    fun `a character that fails to save says so and does not close the sheet`() {
        var closed = false
        val model = model()
        model.pickCharacter("CLOVER") { closed = true }
        assertTrue(model.state.value.characterFailed)
        assertFalse(model.state.value.savingCharacter)
        assertFalse(closed)
    }

    private class FakeAppearance : AppearanceSettings {
        val chosen = MutableStateFlow(false)
        override fun observeDarkChosen() = chosen
        override suspend fun setDarkChosen(dark: Boolean) { chosen.value = dark }
    }

    @Test
    fun `dark theme is saved for PRO and opens PRO otherwise`() {
        val appearance = FakeAppearance()
        val access = MutableStateFlow<FeatureAccess>(FeatureAccess.NeedsPro(PaidFeature.DarkTheme))
        val model = ProfileSettingsViewModel(profiles, pushSwitch, preferences, appearance, access, locale = { Locale.UK })
        assertTrue(model.state.value.darkNeedsPro)

        var openedPro = false
        model.setDarkTheme(true) { openedPro = true }
        assertTrue(openedPro)
        assertFalse(appearance.chosen.value)
        assertFalse(model.state.value.darkTheme)

        access.value = FeatureAccess.Unlimited
        openedPro = false
        model.setDarkTheme(true) { openedPro = true }
        assertFalse(openedPro)
        assertTrue(appearance.chosen.value)
        assertTrue(model.state.value.darkTheme)

        // PRO ends: the choice is kept for later, but the app shows light.
        access.value = FeatureAccess.NeedsPro(PaidFeature.DarkTheme)
        assertFalse(model.state.value.darkTheme)
        model.setDarkTheme(false) { openedPro = true }
        assertFalse(openedPro)
        assertFalse(appearance.chosen.value)
    }
}
