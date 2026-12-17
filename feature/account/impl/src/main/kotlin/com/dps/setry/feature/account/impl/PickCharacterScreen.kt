package com.dps.setry.feature.account.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import com.dps.setry.core.designsystem.api.SetryTextField
import com.dps.setry.core.designsystem.api.SetryTheme
import java.util.Locale

/**
 * Pick your character (Figma 07): the last step of signing up. It asks only for a character
 * and a name; the username is suggested from the name and can be changed in Edit profile.
 */
@Composable
internal fun PickCharacterScreen(
    state: AuthenticationUiState,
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
                .padding(vertical = spacing.space16),
            verticalArrangement = Arrangement.spacedBy(spacing.space12),
        ) {
            Text(
                stringResource(R.string.pick_character_title),
                style = SetryTheme.typography.headingL,
                color = c.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(R.string.profile_character_body), style = SetryTheme.typography.bodyL, color = c.textSecondary)
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(ART_ASPECT)
                    .clip(SetryTheme.shapes.large)
                    .background(picked.tint()),
                contentAlignment = Alignment.Center,
            ) {
                SetryCharacterArt(
                    picked,
                    SetryPose.Wave,
                    modifier = Modifier.fillMaxHeight().padding(spacing.space16),
                    contentDescription = picked.name,
                )
            }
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
            SetryTextField(
                value = state.displayName,
                onValueChange = onNameChange,
                label = stringResource(R.string.pick_character_name),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            AuthenticationError(state.error)
        }
        SetryButton(
            text = stringResource(R.string.pick_character_start),
            onClick = { onStart(picked.name.uppercase(Locale.ROOT)) },
            enabled = !state.isBusy && state.displayName.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(top = spacing.space16),
        )
        // People who signed in from Friends or Activity have not seen the line on Log in or sign up.
        TermsLine(termsUrl, privacyUrl)
        Spacer(Modifier.height(spacing.space16))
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
private const val ART_ASPECT = 1.6f
