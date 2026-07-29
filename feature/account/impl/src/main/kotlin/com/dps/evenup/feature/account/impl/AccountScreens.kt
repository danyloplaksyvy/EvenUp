package com.dps.evenup.feature.account.impl

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.dps.evenup.core.auth.api.AuthIdentity
import com.dps.evenup.core.auth.api.AuthSessionState
import com.dps.evenup.core.designsystem.api.EvenUpCard
import com.dps.evenup.core.designsystem.api.EvenUpPinnedTopBarScaffold
import com.dps.evenup.core.designsystem.api.EvenUpSecondaryButton
import com.dps.evenup.core.designsystem.api.EvenUpTextButton
import com.dps.evenup.core.designsystem.api.EvenUpTheme
import com.dps.evenup.feature.account.api.AuthenticationReason

@Composable
internal fun ContextualGoogleSignInScreen(
    state: AuthenticationUiState,
    reason: AuthenticationReason,
    onGoogle: () -> Unit,
    onCancel: () -> Unit,
) {
    BackHandler(onBack = onCancel)
    EvenUpPinnedTopBarScaffold(
        title = stringResource(R.string.account_sign_in_top_bar),
        onNavigationClick = onCancel,
        navigationContentDescription = stringResource(R.string.account_navigate_back),
    ) { innerPadding ->
        CenteredScrollableContent(innerPadding) {
            Text(
                text = stringResource(R.string.account_evenup_wordmark),
                style = EvenUpTheme.typography.caption,
                color = EvenUpTheme.colors.textSecondary,
            )
            Text(
                text = stringResource(reason.titleResource()),
                style = EvenUpTheme.typography.screenTitle,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(reason.bodyResource()),
                style = EvenUpTheme.typography.body,
                color = EvenUpTheme.colors.textSecondary,
            )
            AuthenticationError(state.error)
            AuthenticationProgress(state)
            GoogleSignInButton(
                onClick = onGoogle,
                enabled = !state.isBusy,
            )
            Text(
                text = stringResource(R.string.account_google_trust),
                style = EvenUpTheme.typography.bodySmall,
                color = EvenUpTheme.colors.textSecondary,
            )
            EvenUpTextButton(
                text = stringResource(R.string.account_cancel),
                onClick = onCancel,
                modifier = Modifier.align(Alignment.CenterHorizontally),
                enabled = !state.isBusy,
            )
        }
    }
}

@Composable
internal fun AccountScreen(
    state: AuthenticationUiState,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
) {
    var showSignOutConfirmation by rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val identity = (state.session as? AuthSessionState.Authenticated)?.identity

    EvenUpPinnedTopBarScaffold(
        title = stringResource(R.string.account_title),
        onNavigationClick = onBack,
        navigationContentDescription = stringResource(R.string.account_navigate_back),
    ) { innerPadding ->
        CenteredScrollableContent(innerPadding) {
            Text(
                text = if (identity != null) {
                    stringResource(R.string.account_signed_in_with_google)
                } else {
                    stringResource(R.string.account_not_signed_in)
                },
                style = EvenUpTheme.typography.screenTitle,
                modifier = Modifier.semantics { heading() },
            )
            if (identity != null) {
                SignedInIdentityCard(identity)
            } else {
                SignedOutIdentityCard()
            }
            AuthenticationError(state.error)
            AuthenticationProgress(state)
            AccountFeaturesCard(signedIn = identity != null)
            if (identity != null) {
                Text(
                    text = stringResource(R.string.account_identity_privacy),
                    style = EvenUpTheme.typography.bodySmall,
                    color = EvenUpTheme.colors.textSecondary,
                )
                Spacer(Modifier.height(EvenUpTheme.spacing.space8))
                EvenUpSecondaryButton(
                    text = stringResource(R.string.account_sign_out),
                    onClick = { showSignOutConfirmation = true },
                    enabled = !state.isBusy,
                )
            } else {
                GoogleSignInButton(
                    onClick = onSignIn,
                    enabled = !state.isBusy && state.session !is AuthSessionState.Resolving,
                )
                Text(
                    text = stringResource(R.string.account_google_trust),
                    style = EvenUpTheme.typography.bodySmall,
                    color = EvenUpTheme.colors.textSecondary,
                )
            }
        }
    }

    if (showSignOutConfirmation) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirmation = false },
            title = { Text(stringResource(R.string.account_sign_out_dialog_title)) },
            text = { Text(stringResource(R.string.account_sign_out_dialog_body)) },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirmation = false }) {
                    Text(stringResource(R.string.account_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutConfirmation = false
                        onSignOut()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.account_sign_out),
                        color = EvenUpTheme.colors.error,
                    )
                }
            },
        )
    }
}

@Composable
private fun CenteredScrollableContent(
    innerPadding: PaddingValues,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .align(Alignment.TopCenter)
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = EvenUpTheme.spacing.space20,
                    vertical = EvenUpTheme.spacing.space24,
                ),
            verticalArrangement = Arrangement.spacedBy(EvenUpTheme.spacing.space16),
            content = content,
        )
    }
}

@Composable
private fun SignedInIdentityCard(identity: AuthIdentity) {
    val displayName = identity.displayName ?: stringResource(R.string.account_google_fallback_name)
    EvenUpCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(EvenUpTheme.spacing.space16),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GoogleProfileAvatar(
                identity = identity,
                displayName = displayName,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(EvenUpTheme.spacing.space4),
            ) {
                Text(
                    text = displayName,
                    style = EvenUpTheme.typography.sectionTitle,
                )
                identity.email?.let { email ->
                    Text(
                        text = email,
                        style = EvenUpTheme.typography.bodySmall,
                        color = EvenUpTheme.colors.textSecondary,
                    )
                }
                Text(
                    text = stringResource(R.string.account_signed_in_with_google),
                    style = EvenUpTheme.typography.caption,
                    color = EvenUpTheme.colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun GoogleProfileAvatar(
    identity: AuthIdentity,
    displayName: String,
) {
    val context = LocalContext.current
    val imageRequest = remember(identity.photoUrl) {
        identity.photoUrl?.let { photoUrl ->
            ImageRequest.Builder(context)
                .data(photoUrl)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .diskCachePolicy(CachePolicy.DISABLED)
                .build()
        }
    }
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = CircleShape,
            color = EvenUpTheme.colors.primary,
            contentColor = EvenUpTheme.colors.onPrimary,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = displayName.accountInitial(),
                    style = EvenUpTheme.typography.sectionTitle,
                )
            }
        }
        if (imageRequest != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = stringResource(
                    R.string.account_profile_photo_description,
                    displayName,
                ),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
private fun SignedOutIdentityCard() {
    EvenUpCard {
        Text(
            text = stringResource(R.string.account_not_signed_in),
            style = EvenUpTheme.typography.sectionTitle,
        )
        Text(
            text = stringResource(R.string.account_signed_out_description),
            style = EvenUpTheme.typography.bodySmall,
            color = EvenUpTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun AccountFeaturesCard(signedIn: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(EvenUpTheme.spacing.space8)) {
        Text(
            text = stringResource(R.string.account_features_heading),
            style = EvenUpTheme.typography.sectionTitle,
        )
        EvenUpCard(contentPadding = PaddingValues(horizontal = EvenUpTheme.spacing.space20)) {
            AccountFeatureRow(
                label = stringResource(R.string.account_feature_ai),
                status = stringResource(
                    if (signedIn) {
                        R.string.account_feature_enabled
                    } else {
                        R.string.account_feature_sign_in_required
                    },
                ),
            )
            HorizontalDivider(color = EvenUpTheme.colors.divider)
            AccountFeatureRow(
                label = stringResource(R.string.account_feature_receipt),
                status = stringResource(
                    if (signedIn) {
                        R.string.account_feature_enabled
                    } else {
                        R.string.account_feature_sign_in_required
                    },
                ),
            )
            HorizontalDivider(color = EvenUpTheme.colors.divider)
            AccountFeatureRow(
                label = stringResource(R.string.account_feature_sharing),
                status = stringResource(R.string.account_feature_available_without_sign_in),
            )
        }
    }
}

@Composable
private fun AccountFeatureRow(
    label: String,
    status: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = EvenUpTheme.spacing.space12)
            .semantics(mergeDescendants = true) {
                contentDescription = "$label, $status"
            },
        horizontalArrangement = Arrangement.spacedBy(EvenUpTheme.spacing.space16),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = EvenUpTheme.typography.body,
        )
        Text(
            text = status,
            modifier = Modifier.weight(1f),
            style = EvenUpTheme.typography.bodySmall,
            color = EvenUpTheme.colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GoogleSignInButton(
    onClick: () -> Unit,
    enabled: Boolean,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp),
        enabled = enabled,
        shape = EvenUpTheme.shapes.button,
        border = BorderStroke(1.dp, GoogleButtonBorder),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = GoogleButtonBackground,
            contentColor = GoogleButtonContent,
            disabledContainerColor = EvenUpTheme.colors.surface,
            disabledContentColor = EvenUpTheme.colors.textTertiary,
        ),
        contentPadding = PaddingValues(horizontal = 12.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_google_g),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = Color.Unspecified,
        )
        Spacer(Modifier.size(10.dp))
        Text(
            text = stringResource(R.string.account_google_continue),
            style = EvenUpTheme.typography.button,
        )
    }
}

@Composable
private fun AuthenticationProgress(state: AuthenticationUiState) {
    if (!state.isBusy && state.session !is AuthSessionState.Resolving) return
    val progressText = stringResource(
        if (state.busyOperation == AuthenticationOperation.SignOut) {
            R.string.account_signing_out
        } else {
            R.string.account_signing_in
        },
    )
    Row(
        modifier = Modifier.semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = progressText
        },
        horizontalArrangement = Arrangement.spacedBy(EvenUpTheme.spacing.space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp))
        Text(
            text = progressText,
            style = EvenUpTheme.typography.bodySmall,
            color = EvenUpTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun AuthenticationError(error: AuthenticationUiError?) {
    if (error == null) return
    val baseMessage = stringResource(
        when (error.category) {
            AuthenticationErrorCategory.ConfigurationMissing -> R.string.account_error_configuration
            AuthenticationErrorCategory.NoCredential -> R.string.account_error_no_credential
            AuthenticationErrorCategory.InvalidCredential -> R.string.account_error_invalid_credential
            AuthenticationErrorCategory.Network -> R.string.account_error_network
            AuthenticationErrorCategory.Unknown -> R.string.account_error_unknown
            AuthenticationErrorCategory.SignOutFailed -> R.string.account_error_sign_out
        },
    )
    Text(
        text = error.diagnosticCode?.let { code ->
            stringResource(R.string.account_error_with_code, baseMessage, code)
        } ?: baseMessage,
        style = EvenUpTheme.typography.bodySmall,
        color = EvenUpTheme.colors.error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
    )
}

private fun AuthenticationReason.titleResource(): Int = when (this) {
    AuthenticationReason.AiDescription -> R.string.account_auth_ai_description_title
    AuthenticationReason.AiClarification -> R.string.account_auth_ai_clarification_title
    AuthenticationReason.ReceiptScan -> R.string.account_auth_receipt_title
}

private fun AuthenticationReason.bodyResource(): Int = when (this) {
    AuthenticationReason.AiDescription -> R.string.account_auth_ai_description_body
    AuthenticationReason.AiClarification -> R.string.account_auth_ai_clarification_body
    AuthenticationReason.ReceiptScan -> R.string.account_auth_receipt_body
}

private fun String.accountInitial(): String =
    trim().firstOrNull()?.uppercaseChar()?.toString() ?: "G"

private val GoogleButtonBackground = Color(0xFFFFFFFF)
private val GoogleButtonBorder = Color(0xFF747775)
private val GoogleButtonContent = Color(0xFF1F1F1F)
