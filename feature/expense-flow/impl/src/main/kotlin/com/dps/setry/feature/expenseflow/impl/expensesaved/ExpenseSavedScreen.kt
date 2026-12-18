package com.dps.setry.feature.expenseflow.impl.expensesaved

import com.dps.setry.feature.expenseflow.impl.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import com.dps.setry.core.designsystem.api.LocalSetryExpenseFlowClose
import com.dps.setry.core.designsystem.api.SetryButton
import com.dps.setry.core.designsystem.api.SetryButtonStyle
import com.dps.setry.core.designsystem.api.SetryCharacter
import com.dps.setry.core.designsystem.api.SetryCharacterArt
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryPose
import com.dps.setry.core.designsystem.api.SetrySectionHeader
import com.dps.setry.core.designsystem.api.SetrySurfaceCard
import com.dps.setry.core.designsystem.api.SetryTextButton
import com.dps.setry.core.designsystem.api.SetryTheme

@Composable
fun ExpenseSavedScreen(
    uiState: ExpenseSavedUiState,
    onEvent: (ExpenseSavedUiEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(uiState.snackbarMessageId) {
        val message = uiState.snackbarMessage
        if (uiState.snackbarMessageId != 0L && message != null) {
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short,
            )
        }
    }

    Box(modifier = modifier.fillMaxSize().background(SetryTheme.colors.bgCanvas)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = SetryTheme.spacing.space20,
                    vertical = SetryTheme.spacing.space20,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
        ) {
            SuccessHeader()
            SetrySectionHeader("Share with someone not on Split Pay", modifier = Modifier.fillMaxWidth())
            AccessDetailsCard(uiState = uiState, onEvent = onEvent)
            QrAccessCard(uiState = uiState, onEvent = onEvent)
            ShareActions(uiState = uiState, onEvent = onEvent)
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .systemBarsPadding()
                .padding(horizontal = SetryTheme.spacing.space16)
                .padding(bottom = SetryTheme.spacing.space16),
        )
    }
}

/** v2 success header in the style of Figma ui v2 › 22 All square: a cheering mascot. */
@Composable
private fun SuccessHeader() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
    ) {
        SetryCharacterArt(
            character = SetryCharacter.Clover,
            pose = SetryPose.Cheer,
            modifier = Modifier
                .fillMaxWidth(SUCCESS_ART_WIDTH_FRACTION)
                .semantics { contentDescription = "Expense saved confirmation" },
        )
        Text(
            text = "Expense saved",
            modifier = Modifier.semantics { contentDescription = "Expense saved successfully" },
            style = SetryTheme.typography.headingL,
            color = SetryTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Your split is ready to share.",
            style = SetryTheme.typography.bodyL,
            color = SetryTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

private const val SUCCESS_ART_WIDTH_FRACTION = 0.4f

@Composable
private fun QrAccessCard(
    uiState: ExpenseSavedUiState,
    onEvent: (ExpenseSavedUiEvent) -> Unit,
) {
    val qrAccessUrl = uiState.qrAccessUrl
    val qrCodeMatrix = remember(qrAccessUrl) {
        qrAccessUrl?.let(QrCodeGenerator::encode)
    }

    SetrySurfaceCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = uiState.canOpenQr) { onEvent(ExpenseSavedUiEvent.QrOpenClick) }
            .semantics {
                role = Role.Button
                contentDescription = if (uiState.canOpenQr) {
                    "Scan or tap to open the expense breakdown without entering the guest code"
                } else {
                    "Expense breakdown QR code is not ready"
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SetryTheme.spacing.space16),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
        ) {
            Text(
                text = "Scan or tap to open",
                style = SetryTheme.typography.sectionTitle,
                color = SetryTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Opens without code",
                style = SetryTheme.typography.bodySmall,
                color = SetryTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            if (qrCodeMatrix != null) {
                QrCodeCanvas(matrix = qrCodeMatrix)
            } else {
                Text(
                    text = "QR code will appear when the link and guest code are ready.",
                    style = SetryTheme.typography.bodySmall,
                    color = SetryTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun QrCodeCanvas(
    matrix: QrCodeMatrix,
    modifier: Modifier = Modifier,
) {
    val backgroundColor = SetryTheme.colors.surfaceElevated
    val moduleColor = SetryTheme.colors.textPrimary
    val quietZoneModules = 4

    Canvas(
        modifier = modifier
            .size(192.dp)
            .semantics {
                contentDescription = "QR code that opens the expense breakdown without entering a guest code"
            },
    ) {
        val moduleCount = matrix.size + quietZoneModules * 2
        val moduleSize = minOf(size.width, size.height) / moduleCount
        val qrSize = moduleSize * moduleCount
        val left = (size.width - qrSize) / 2f
        val top = (size.height - qrSize) / 2f

        drawRect(
            color = backgroundColor,
            topLeft = Offset(left, top),
            size = Size(qrSize, qrSize),
        )

        for (y in 0 until matrix.size) {
            for (x in 0 until matrix.size) {
                if (matrix[x, y]) {
                    drawRect(
                        color = moduleColor,
                        topLeft = Offset(
                            x = left + (x + quietZoneModules) * moduleSize,
                            y = top + (y + quietZoneModules) * moduleSize,
                        ),
                        size = Size(moduleSize, moduleSize),
                    )
                }
            }
        }
    }
}

@Composable
private fun AccessDetailsCard(
    uiState: ExpenseSavedUiState,
    onEvent: (ExpenseSavedUiEvent) -> Unit,
) {
    SetrySurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SetryTheme.spacing.space16, vertical = SetryTheme.spacing.space12),
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
        ) {
            LinkDetailRow(uiState = uiState, onEvent = onEvent)
            HorizontalDivider(color = SetryTheme.colors.divider)
            GuestCodeRow(uiState = uiState, onEvent = onEvent)
        }
    }
}

@Composable
private fun LinkDetailRow(
    uiState: ExpenseSavedUiState,
    onEvent: (ExpenseSavedUiEvent) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space4),
        ) {
            Text(
                text = "Link",
                style = SetryTheme.typography.caption,
                color = SetryTheme.colors.textSecondary,
            )
            Text(
                text = uiState.bareShareLink.ifBlank { "Not available" },
                modifier = Modifier.semantics {
                    contentDescription = "Share link. Use Copy link to copy only the full URL."
                },
                style = SetryTheme.typography.body,
                color = SetryTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        SetryTextButton(
            text = "Copy link",
            onClick = { onEvent(ExpenseSavedUiEvent.CopyLinkClick) },
            enabled = uiState.canCopyLink,
            modifier = Modifier.semantics { contentDescription = uiState.copyLinkContentDescription },
        )
    }
}

@Composable
private fun GuestCodeRow(
    uiState: ExpenseSavedUiState,
    onEvent: (ExpenseSavedUiEvent) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space4),
        ) {
            Text(
                text = "Guest code",
                style = SetryTheme.typography.caption,
                color = SetryTheme.colors.textSecondary,
            )
            Text(
                text = uiState.guestCodeHelperText,
                style = SetryTheme.typography.bodySmall,
                color = SetryTheme.colors.textSecondary,
            )
        }
        GuestCodeChip(uiState = uiState, onEvent = onEvent)
    }
}

@Composable
private fun GuestCodeChip(
    uiState: ExpenseSavedUiState,
    onEvent: (ExpenseSavedUiEvent) -> Unit,
) {
    Surface(
        modifier = Modifier
            .defaultMinSize(minHeight = 44.dp)
            .clickable(enabled = uiState.canCopyCode) { onEvent(ExpenseSavedUiEvent.CopyCodeClick) }
            .semantics {
                role = Role.Button
                contentDescription = uiState.guestCodeCopyContentDescription
            },
        shape = SetryTheme.shapes.chip,
        color = SetryTheme.colors.surfaceElevated,
        contentColor = if (uiState.canCopyCode) SetryTheme.colors.textPrimary else SetryTheme.colors.textTertiary,
        border = BorderStroke(1.dp, SetryTheme.colors.border),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = SetryTheme.spacing.space12,
                vertical = SetryTheme.spacing.space8,
            ),
            horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = uiState.normalizedGuestCode.ifBlank { "Not available" },
                style = SetryTheme.typography.button,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (uiState.canCopyCode) {
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = SetryTheme.colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun ShareActions(
    uiState: ExpenseSavedUiState,
    onEvent: (ExpenseSavedUiEvent) -> Unit,
) {
    val close = LocalSetryExpenseFlowClose.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
    ) {
        SetryButton(
            text = "Share link and code",
            onClick = { onEvent(ExpenseSavedUiEvent.ShareInviteClick) },
            enabled = uiState.canShareInvite,
            leadingIcon = SetryIcon.Link,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "Share invite with link and guest code" },
        )
        if (uiState.inGroup) {
            SetryButton(
                text = stringResource(R.string.saved_back_to_group),
                onClick = { onEvent(ExpenseSavedUiEvent.BackToGroupClick) },
                style = SetryButtonStyle.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
        } else if (close != null) {
            SetryButton(
                text = "Done",
                onClick = close,
                style = SetryButtonStyle.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        SetryButton(
            text = if (uiState.isWorking) "Starting..." else "Add another expense",
            onClick = { onEvent(ExpenseSavedUiEvent.AddAnotherClick) },
            enabled = !uiState.isWorking,
            style = SetryButtonStyle.Text,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "Add another expense" },
        )
    }
}
