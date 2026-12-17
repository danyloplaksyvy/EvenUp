package com.dps.setry.core.designsystem.api

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource

/** Splash (Figma 01): the Split Pay wordmark over the cast and the pizza, on brand green. */
@Composable
fun SetrySplash(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxSize()
            .background(SetryTheme.colors.bgBrand)
            // The splash covers the app while it starts; taps must not reach what is underneath.
            .clickable(interactionSource = null, indication = null, onClick = {}),
    ) {
        Image(
            painter = painterResource(SetryLogo.StackedWhite.res),
            contentDescription = "Split Pay",
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = SetryTheme.spacing.space32)
                // Figma 01: the logo is 379 of the 430 points wide.
                .fillMaxWidth(LOGO_WIDTH),
        )
        SetrySceneImage(
            scene = SetryScene.Splash,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            contentScale = ContentScale.FillWidth,
        )
    }
}

private const val LOGO_WIDTH = 379f / 430f
