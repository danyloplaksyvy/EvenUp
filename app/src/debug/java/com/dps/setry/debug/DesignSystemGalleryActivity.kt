package com.dps.setry.debug

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.dps.setry.core.designsystem.api.SetryDesignSystemGallery
import com.dps.setry.core.designsystem.api.SetryTheme

/**
 * Debug-only gallery of the v2 design system components.
 * Open with: adb shell am start -n com.dps.setry.dev/com.dps.setry.debug.DesignSystemGalleryActivity
 */
class DesignSystemGalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { SetryTheme { SetryDesignSystemGallery() } }
    }
}
