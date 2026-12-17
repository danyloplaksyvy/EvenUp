package com.dps.setry.feature.account.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.dps.setry.core.designsystem.api.SetryButton
import com.dps.setry.core.designsystem.api.SetryCharacter
import com.dps.setry.core.designsystem.api.SetryCharacterArt
import com.dps.setry.core.designsystem.api.SetryCharacterTile
import com.dps.setry.core.designsystem.api.SetryPose
import com.dps.setry.core.designsystem.api.SetryInput
import com.dps.setry.core.designsystem.api.SetryTheme
import java.util.Locale

/**
 * Pick your character (Figma 07): the last step of signing up. It asks only for a character
 * and a name; the username is suggested from the name and can be changed in Edit profile.
 */
@Composable
internal fun PickCharacterScreen(
    state: AuthenticationUiState,
    showTerms: Boolean,
    termsUrl: String,
    privacyUrl: String,
    onNameChange: (String) -> Unit,
    onStart: (characterKey: String) -> Unit,
) {
    var picked by rememberSaveable { mutableStateOf(SetryCharacter.Clover) }
    val spacing = SetryTheme.spacing
    val c = SetryTheme.colors
    Column(
        Modifier
            .fillMaxSize()
            .background(c.bgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = spacing.space20),
    ) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = spacing.space16, bottom = spacing.space20),
        ) {
            Text(
                stringResource(R.string.pick_character_title),
                style = SetryTheme.typography.headingL,
                color = c.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(spacing.space8))
            Text(stringResource(R.string.profile_character_body), style = SetryTheme.typography.bodyL, color = c.textSecondary)
            Spacer(Modifier.height(spacing.space20))
            CharacterStage(picked)
            Spacer(Modifier.height(spacing.space20))
            Column(verticalArrangement = Arrangement.spacedBy(spacing.space8)) {
                SetryCharacter.entries.chunked(COLUMNS).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.space8)) {
                        row.forEach { character ->
                            SetryCharacterTile(
                                character = character,
                                selected = character == picked,
                                onClick = { picked = character },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(spacing.space20))
            SetryInput(
                value = state.displayName,
                onValueChange = onNameChange,
                label = stringResource(R.string.pick_character_name),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done,
                ),
            )
            AuthenticationError(state.error)
        }
        SetryButton(
            text = stringResource(R.string.pick_character_start),
            onClick = { onStart(picked.name.uppercase(Locale.ROOT)) },
            enabled = !state.isBusy && state.displayName.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        )
        // Signing in from Friends, Activity or Profile does not pass Log in or sign up and its terms line.
        if (showTerms) {
            Spacer(Modifier.height(spacing.space12))
            TermsLine(termsUrl, privacyUrl)
        }
        Spacer(Modifier.height(spacing.space16))
    }
}

/**
 * Figma 07 stage: 390 × 248 in the picked character's tint, with the waving character
 * 240 × 260 standing in it and reaching 10 over its top edge.
 */
@Composable
private fun CharacterStage(picked: SetryCharacter) {
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .aspectRatio(STAGE_WIDTH / STAGE_HEIGHT),
    ) {
        Box(
            Modifier
                .matchParentSize()
                .clip(SetryTheme.shapes.large)
                .background(picked.tint()),
        )
        SetryCharacterArt(
            picked,
            SetryPose.Wave,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = -maxHeight * (ART_OVERFLOW_TOP / STAGE_HEIGHT))
                .size(
                    width = maxWidth * (ART_WIDTH / STAGE_WIDTH),
                    height = maxHeight * (ART_HEIGHT / STAGE_HEIGHT),
                ),
            contentDescription = picked.name,
        )
    }
}

@Composable
private fun SetryCharacter.tint(): Color {
    val c = SetryTheme.colors
    return when (this) {
        SetryCharacter.Boo -> c.tintSky
        SetryCharacter.Puff -> c.tintPink
        SetryCharacter.Rosie -> c.tintRed
        SetryCharacter.Nova -> c.tintYellow
        SetryCharacter.Tri -> c.tintBlue
        SetryCharacter.Lovey -> c.tintOrange
        SetryCharacter.Clover -> c.tintGreen
        SetryCharacter.Gum -> c.tintPurple
    }
}

private const val COLUMNS = 4
private const val STAGE_WIDTH = 390f
private const val STAGE_HEIGHT = 248f
private const val ART_WIDTH = 240f
private const val ART_HEIGHT = 260f
private const val ART_OVERFLOW_TOP = 10f
