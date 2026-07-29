package com.dps.evenup.core.auth.impl

import com.dps.evenup.core.auth.api.AuthProviderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GoogleIdentityMapperTest {
    @Test
    fun `provider profile wins and identity values are normalized`() {
        val identity = mapGoogleIdentity(
            providerId = "google.com",
            providerDisplayName = "  Danylo  ",
            providerEmail = "  danylo@example.com ",
            providerPhotoUrl = "https://images.example.com/avatar.png",
            fallbackDisplayName = "Fallback",
            fallbackEmail = "fallback@example.com",
            fallbackPhotoUrl = "https://images.example.com/fallback.png",
            isEmailVerified = false,
        )

        requireNotNull(identity)
        assertEquals(AuthProviderType.Google, identity.provider)
        assertEquals("Danylo", identity.displayName)
        assertEquals("danylo@example.com", identity.email)
        assertEquals("https://images.example.com/avatar.png", identity.photoUrl)
        assertEquals(false, identity.isEmailVerified)
    }

    @Test
    fun `missing provider values use Firebase fallbacks`() {
        val identity = mapGoogleIdentity(
            providerId = "google.com",
            providerDisplayName = null,
            providerEmail = " ",
            providerPhotoUrl = null,
            fallbackDisplayName = "Google account",
            fallbackEmail = "fallback@example.com",
            fallbackPhotoUrl = "https://images.example.com/fallback.png",
            isEmailVerified = true,
        )

        requireNotNull(identity)
        assertEquals("Google account", identity.displayName)
        assertEquals("fallback@example.com", identity.email)
        assertEquals("https://images.example.com/fallback.png", identity.photoUrl)
    }

    @Test
    fun `non-https and malformed profile photos are omitted`() {
        val identity = mapGoogleIdentity(
            providerId = "google.com",
            providerDisplayName = null,
            providerEmail = null,
            providerPhotoUrl = "http://images.example.com/avatar.png",
            fallbackDisplayName = null,
            fallbackEmail = null,
            fallbackPhotoUrl = "not a URL",
            isEmailVerified = false,
        )

        requireNotNull(identity)
        assertNull(identity.photoUrl)
    }

    @Test
    fun `non-Google providers are rejected`() {
        assertNull(
            mapGoogleIdentity(
                providerId = "password",
                providerDisplayName = "Name",
                providerEmail = "name@example.com",
                providerPhotoUrl = "https://images.example.com/avatar.png",
                fallbackDisplayName = null,
                fallbackEmail = null,
                fallbackPhotoUrl = null,
                isEmailVerified = true,
            ),
        )
    }
}
