package com.dps.setry.feature.account.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.dps.setry.core.designsystem.api.SetryInput
import com.dps.setry.core.designsystem.api.SetryButton
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import com.dps.setry.core.designsystem.api.SetryLightStatusBarIcons
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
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
 * Log in or sign up (Figma 05): the scene fills the top edge to edge, a white card overlaps it.
 * Continuing accepts the terms and privacy policy, which the line at the bottom says.
 */
@Composable
internal fun SignUpScreen(
    state: AuthenticationUiState,
    email: EmailCodeUiState,
    emailSignInEnabled: Boolean,
    termsUrl: String,
    privacyUrl: String,
    onEmailChange: (String) -> Unit,
    onSendCode: () -> Unit,
    onGoogle: () -> Unit,
    onNotNow: () -> Unit,
) {
    SetryLightStatusBarIcons()
    val spacing = SetryTheme.spacing
    val c = SetryTheme.colors
    BoxWithConstraints(Modifier.fillMaxSize().background(c.bgSurface)) {
        val sceneHeight = maxWidth / SCENE_ASPECT
        val cardMinHeight = maxHeight - sceneHeight + spacing.space20
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            // Figma: the 430 × 340 scene runs under the status bar; the card starts 20 above its end.
            SetrySceneImage(
                scene = SetryScene.SignIn,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(sceneHeight)
                    .background(c.bgBrand),
                contentScale = ContentScale.FillWidth,
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = cardMinHeight)
                    .offset(y = -spacing.space20)
                    .clip(SetryTheme.shapes.bottomSheet)
                    .background(c.bgSurface)
                    .navigationBarsPadding()
                    .padding(start = spacing.space20, end = spacing.space20, top = spacing.space48, bottom = spacing.space40),
                // The terms line sits at the bottom, under a gap of at least 44 (Figma spacer).
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        stringResource(R.string.sign_up_title),
                        style = SetryTheme.typography.headingL,
                        color = c.textPrimary,
                        modifier = Modifier.semantics { heading() },
                    )
                    Spacer(Modifier.height(spacing.space8))
                    Text(
                        stringResource(if (emailSignInEnabled) R.string.sign_up_body_email else R.string.sign_up_body),
                        style = SetryTheme.typography.bodyL,
                        color = c.textSecondary,
                    )
                    if (emailSignInEnabled) {
                        Spacer(Modifier.height(spacing.space24))
                        SetryInput(
                            value = email.email,
                            onValueChange = onEmailChange,
                            label = stringResource(R.string.sign_up_email_label),
                            placeholder = stringResource(R.string.sign_up_email_placeholder),
                            error = email.problem?.let { stringResource(it.message()) },
                            enabled = !email.isBusy && !state.isBusy,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Done,
                            ),
                        )
                        Spacer(Modifier.height(spacing.space20))
                        SetryButton(
                            text = stringResource(R.string.sign_up_send_code),
                            onClick = onSendCode,
                            enabled = email.canSendCode && !state.isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(spacing.space24))
                        OrDivider()
                        Spacer(Modifier.height(spacing.space24))
                    } else {
                        Spacer(Modifier.height(spacing.space20))
                    }
                    AuthenticationError(state.error)
                    GoogleSignInButton(
                        onClick = onGoogle,
                        enabled = !state.isBusy && !email.isBusy && state.session !is AuthSessionState.Resolving,
                    )
                    Spacer(Modifier.height(spacing.space8))
                    SetryTextButton(
                        text = stringResource(R.string.sign_up_not_now),
                        onClick = onNotNow,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        enabled = !state.isBusy,
                    )
                    Spacer(Modifier.height(spacing.space40))
                }
                TermsLine(termsUrl, privacyUrl)
            }
        }
    }
}

/** "or" between the email and Google ways in (Figma 05). */
@Composable
private fun OrDivider() {
    val c = SetryTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f), color = c.borderSubtle)
        Text(
            stringResource(R.string.sign_up_or),
            style = SetryTheme.typography.bodyM,
            color = c.textSecondary,
            modifier = Modifier.padding(horizontal = SetryTheme.spacing.space12),
        )
        HorizontalDivider(Modifier.weight(1f), color = c.borderSubtle)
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
        modifier = Modifier.fillMaxWidth(),
    )
}

private const val TERMS = "\u0000terms\u0000"
private const val PRIVACY = "\u0000privacy\u0000"

/** Figma 05: the sign-in scene is 430 × 340. */
private const val SCENE_ASPECT = 430f / 340f
