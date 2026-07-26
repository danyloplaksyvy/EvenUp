package com.dps.evenup.feature.account.impl

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.dps.evenup.core.auth.api.AuthSessionState
import com.dps.evenup.core.designsystem.api.EvenUpPrimaryButton
import com.dps.evenup.core.designsystem.api.EvenUpSecondaryButton
import com.dps.evenup.core.designsystem.api.EvenUpTextButton
import com.dps.evenup.core.designsystem.api.EvenUpTheme

@Composable
internal fun GoogleAuthenticationScreen(
    state: AuthenticationUiState,
    reason: String,
    onGoogle: () -> Unit,
    onCancel: () -> Unit,
) {
    AuthenticationPage(
        title = "Continue with Google",
        body = reason,
        errorMessage = state.errorMessage,
    ) {
        if (state.isBusy) {
            CircularProgressIndicator(
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Text("Signing in…", color = EvenUpTheme.colors.textSecondary)
        }
        EvenUpPrimaryButton(
            text = "Continue with Google",
            onClick = onGoogle,
            enabled = !state.isBusy,
        )
        Text(
            text = "EvenUp uses your Google sign-in only to authorize AI and receipt parsing. " +
                "Your email is not stored in the app.",
            color = EvenUpTheme.colors.textSecondary,
            style = MaterialTheme.typography.bodySmall,
        )
        EvenUpTextButton("Cancel", onCancel)
    }
}

@Composable
internal fun AuthenticationStatusScreen(
    state: AuthenticationUiState,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
) {
    val signedIn = state.session is AuthSessionState.Authenticated
    AuthenticationPage(
        title = "Authentication",
        body = if (signedIn) {
            "Signed in with Google"
        } else {
            "Sign in with Google when you want to use AI or scan a receipt."
        },
        errorMessage = state.errorMessage,
    ) {
        if (state.isBusy || state.session is AuthSessionState.Resolving) {
            CircularProgressIndicator(
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (signedIn) {
            EvenUpSecondaryButton(
                text = "Sign out",
                onClick = onSignOut,
                enabled = !state.isBusy,
            )
        } else {
            EvenUpPrimaryButton(
                text = "Continue with Google",
                onClick = onSignIn,
                enabled = !state.isBusy,
            )
        }
        EvenUpTextButton("Back", onBack)
    }
}

@Composable
private fun AuthenticationPage(
    title: String,
    body: String,
    errorMessage: String?,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = EvenUpTheme.spacing.space24,
                vertical = EvenUpTheme.spacing.space40,
            ),
        verticalArrangement = Arrangement.spacedBy(EvenUpTheme.spacing.space16),
    ) {
        Spacer(Modifier.height(EvenUpTheme.spacing.space24))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(body, color = EvenUpTheme.colors.textSecondary)
        errorMessage?.let {
            Text(
                text = it,
                color = EvenUpTheme.colors.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
        content()
    }
}
