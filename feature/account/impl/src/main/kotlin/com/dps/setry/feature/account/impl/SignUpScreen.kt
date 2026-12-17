package com.dps.setry.feature.account.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import com.dps.setry.core.designsystem.api.SetryScene
import com.dps.setry.core.designsystem.api.SetrySceneImage
import com.dps.setry.core.designsystem.api.SetryTextButton
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.core.auth.api.AuthSessionState

/**
 * Log in or sign up (Figma 05). Google only for now; email codes wait for their own task.
 * Continuing accepts the terms and privacy policy, which the line under the buttons says.
 */
@Composable
internal fun SignUpScreen(
    state: AuthenticationUiState,
    termsUrl: String,
    privacyUrl: String,
    onGoogle: () -> Unit,
    onNotNow: () -> Unit,
) {
    val spacing = SetryTheme.spacing
    val c = SetryTheme.colors
    Box(Modifier.fillMaxSize().background(c.bgBrand)) {
        SetrySceneImage(
            scene = SetryScene.SignIn,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .fillMaxWidth()
                .fillMaxHeight(SCENE_HEIGHT),
            contentScale = ContentScale.Fit,
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(SetryTheme.shapes.bottomSheet)
                .background(c.bgCanvas)
                .navigationBarsPadding()
                .padding(horizontal = spacing.space20, vertical = spacing.space24),
            verticalArrangement = Arrangement.spacedBy(spacing.space12),
        ) {
            Text(
                stringResource(R.string.sign_up_title),
                style = SetryTheme.typography.headingL,
                color = c.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(R.string.sign_up_body), style = SetryTheme.typography.bodyL, color = c.textSecondary)
            AuthenticationError(state.error)
            GoogleSignInButton(
                onClick = onGoogle,
                enabled = !state.isBusy && state.session !is AuthSessionState.Resolving,
            )
            SetryTextButton(
                text = stringResource(R.string.sign_up_not_now),
                onClick = onNotNow,
                modifier = Modifier.align(Alignment.CenterHorizontally),
                enabled = !state.isBusy,
            )
            TermsLine(termsUrl, privacyUrl)
        }
    }
}

@Composable
internal fun TermsLine(termsUrl: String, privacyUrl: String) {
    val terms = stringResource(R.string.sign_up_terms)
    val privacy = stringResource(R.string.sign_up_privacy)
    val template = stringResource(R.string.sign_up_terms_line, TERMS, PRIVACY)
    val linkStyle = TextLinkStyles(SpanStyle(color = SetryTheme.colors.textLink))
    val text = buildAnnotatedString {
        var rest = template
        while (rest.isNotEmpty()) {
            val next = listOf(TERMS, PRIVACY).mapNotNull { key -> rest.indexOf(key).takeIf { it >= 0 }?.let { it to key } }
                .minByOrNull { it.first }
            if (next == null) {
                append(rest)
                break
            }
            append(rest.substring(0, next.first))
            val (label, url) = if (next.second == TERMS) terms to termsUrl else privacy to privacyUrl
            if (url.isBlank()) append(label) else withLink(LinkAnnotation.Url(url, linkStyle)) { append(label) }
            rest = rest.substring(next.first + next.second.length)
        }
    }
    Text(
        text,
        style = SetryTheme.typography.caption,
        color = SetryTheme.colors.textSecondary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = SetryTheme.spacing.space8),
    )
}

private const val TERMS = "\u0000terms\u0000"
private const val PRIVACY = "\u0000privacy\u0000"

/** The scene sits above the sheet, like the onboarding scenes. */
private const val SCENE_HEIGHT = 0.55f
