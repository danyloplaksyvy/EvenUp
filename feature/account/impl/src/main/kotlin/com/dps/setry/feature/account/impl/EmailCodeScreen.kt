package com.dps.setry.feature.account.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.dps.setry.core.designsystem.api.SetryButton
import com.dps.setry.core.designsystem.api.SetryButtonStyle
import com.dps.setry.core.designsystem.api.SetryCodeCell
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryIconButton
import com.dps.setry.core.designsystem.api.SetryIconImage
import com.dps.setry.core.designsystem.api.SetryIconSize
import com.dps.setry.core.designsystem.api.SetryKey
import com.dps.setry.core.designsystem.api.SetryKeypad
import com.dps.setry.core.designsystem.api.SetryTheme

/** Check your email (Figma 06), with the wrong-code state (06b). */
@Composable
internal fun EmailCodeScreen(
    state: EmailCodeUiState,
    onDigit: (Int) -> Unit,
    onDelete: () -> Unit,
    onResend: () -> Unit,
    onBack: () -> Unit,
) {
    val spacing = SetryTheme.spacing
    val c = SetryTheme.colors
    Column(
        Modifier
            .fillMaxSize()
            .background(c.bgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = spacing.space20),
    ) {
        Spacer(Modifier.height(spacing.space16))
        SetryIconButton(
            icon = SetryIcon.ArrowLeft,
            contentDescription = stringResource(R.string.email_code_back),
            onClick = onBack,
        )
        Spacer(Modifier.height(spacing.space24 + spacing.space4))
        Text(
            stringResource(R.string.email_code_title),
            style = SetryTheme.typography.headingL,
            color = c.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(spacing.space8))
        Text(
            stringResource(R.string.email_code_body, state.email),
            style = SetryTheme.typography.bodyL,
            color = c.textSecondary,
        )
        Spacer(Modifier.height(spacing.space24))
        CodeCells(state)
        Spacer(Modifier.height(spacing.space24))
        Below(state, onResend)
        Spacer(Modifier.weight(1f))
        SetryKeypad(
            onKey = { key ->
                when (key) {
                    is SetryKey.Digit -> onDigit(key.value)
                    SetryKey.Backspace -> onDelete()
                    SetryKey.Decimal -> Unit
                }
            },
            backspaceContentDescription = stringResource(R.string.email_code_delete_digit),
            showDecimal = false,
        )
        Spacer(Modifier.height(spacing.space16))
    }
}

@Composable
private fun CodeCells(state: EmailCodeUiState) {
    val description = stringResource(R.string.email_code_cells, state.code.length)
    Row(
        Modifier
            .fillMaxWidth()
            .semantics { contentDescription = description },
        // Figma: six equal cells with even gaps across the width.
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
    ) {
        repeat(EmailCodeViewModel.CODE_LENGTH) { index ->
            SetryCodeCell(
                digit = state.code.getOrNull(index)?.toString().orEmpty(),
                focused = !state.codeIsWrong && index == state.code.length,
                error = state.codeIsWrong,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** The countdown to a new code, or what went wrong and the Send a new code button. */
@Composable
private fun Below(state: EmailCodeUiState, onResend: () -> Unit) {
    val spacing = SetryTheme.spacing
    val c = SetryTheme.colors
    val problem = state.problem
    if (problem != null) {
        Row(
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(spacing.space12),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SetryIconImage(
                SetryIcon.Alert,
                contentDescription = null,
                tint = c.statusDanger,
                modifier = Modifier.size(SetryIconSize.S),
            )
            Text(stringResource(problem.message()), style = SetryTheme.typography.bodyL, color = c.statusDanger)
        }
        Spacer(Modifier.height(spacing.space20))
    }
    if (problem == null && state.resendInSeconds > 0) {
        Text(
            stringResource(R.string.email_code_new_in, state.resendInSeconds.asMinutesAndSeconds()),
            style = SetryTheme.typography.bodyM,
            color = c.textSecondary,
        )
    } else if (problem != EmailCodeProblem.Unavailable) {
        SetryButton(
            text = if (state.resendInSeconds > 0) {
                stringResource(R.string.email_code_new_in, state.resendInSeconds.asMinutesAndSeconds())
            } else {
                stringResource(R.string.email_code_send_new)
            },
            onClick = onResend,
            style = SetryButtonStyle.Secondary,
            enabled = state.canResend,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

internal fun EmailCodeProblem.message(): Int = when (this) {
    EmailCodeProblem.InvalidEmail -> R.string.email_code_problem_invalid_email
    EmailCodeProblem.WrongCode -> R.string.email_code_problem_wrong
    EmailCodeProblem.Expired -> R.string.email_code_problem_expired
    EmailCodeProblem.TooManyRequests -> R.string.email_code_problem_too_many
    EmailCodeProblem.Unavailable -> R.string.email_code_problem_unavailable
    EmailCodeProblem.Network -> R.string.email_code_problem_network
    EmailCodeProblem.SignInFailed -> R.string.email_code_problem_sign_in
}

private fun Int.asMinutesAndSeconds(): String = "%d:%02d".format(this / SECONDS_PER_MINUTE, this % SECONDS_PER_MINUTE)

private const val SECONDS_PER_MINUTE = 60
