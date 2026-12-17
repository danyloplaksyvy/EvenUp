package com.dps.setry.feature.expenseflow.impl.receiptscan

import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import com.dps.setry.core.designsystem.api.SetryButton
import com.dps.setry.core.designsystem.api.SetryButtonSize
import com.dps.setry.core.designsystem.api.SetryButtonStyle
import com.dps.setry.core.designsystem.api.SetryCard
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryIconButton
import com.dps.setry.core.designsystem.api.SetryIconButtonStyle
import com.dps.setry.core.designsystem.api.SetryLightStatusBarIcons
import com.dps.setry.core.designsystem.api.SetryPrimaryButton
import com.dps.setry.core.designsystem.api.SetryScanViewfinder
import com.dps.setry.core.designsystem.api.SetryShutterButton
import com.dps.setry.core.designsystem.api.SetryTextButton
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.core.designsystem.api.SetryValidationMessage
import com.dps.setry.feature.expenseflow.impl.R

/** Figma: ui v2 › 13 Scan receipt. The PRO pill waits for Phase 7. */
@Composable
fun ReceiptScanScreen(
    uiState: ReceiptScanUiState,
    cameraController: LifecycleCameraController,
    onEvent: (ReceiptScanUiEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SetryTheme.colors
    val spacing = SetryTheme.spacing
    SetryLightStatusBarIcons()
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(c.bgInverse),
    ) {
        ReceiptCameraPreview(cameraController = cameraController, modifier = Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.space20, vertical = spacing.space8),
            ) {
                SetryIconButton(
                    icon = SetryIcon.X,
                    contentDescription = stringResource(R.string.scan_close),
                    onClick = { onEvent(ReceiptScanUiEvent.BackClick) },
                    style = SetryIconButtonStyle.Surface,
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = spacing.space40, vertical = spacing.space24),
            ) {
                SetryScanViewfinder(modifier = Modifier.fillMaxSize(), showScanLine = uiState.isParsing)
            }
            Text(
                text = stringResource(if (uiState.isParsing) R.string.scan_reading else R.string.scan_hint),
                style = SetryTheme.typography.bodyLStrong,
                color = c.textInverse,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(horizontal = spacing.space24)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
            Spacer(Modifier.height(spacing.space24))
            SetryShutterButton(
                onClick = { onEvent(ReceiptScanUiEvent.CaptureClick) },
                contentDescription = stringResource(R.string.scan_capture),
                enabled = uiState.captureEnabled,
            )
            Spacer(Modifier.height(spacing.space24))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.space8)) {
                SetryButton(
                    text = stringResource(R.string.scan_type_items),
                    onClick = { onEvent(ReceiptScanUiEvent.ManualFallbackClick) },
                    style = SetryButtonStyle.Inverse,
                    size = SetryButtonSize.M,
                )
                SetryButton(
                    text = stringResource(R.string.scan_choose_photo),
                    onClick = { onEvent(ReceiptScanUiEvent.GalleryClick) },
                    style = SetryButtonStyle.Inverse,
                    size = SetryButtonSize.M,
                    enabled = uiState.galleryEnabled,
                )
            }
            Spacer(Modifier.height(spacing.space8))
        }
        uiState.errorMessage?.let { message ->
            ReceiptScanErrorOverlay(
                message = message,
                primaryActionLabel = uiState.errorPrimaryActionLabel,
                onTryAgain = { onEvent(ReceiptScanUiEvent.TryAgainClick) },
                onManualFallback = { onEvent(ReceiptScanUiEvent.ManualFallbackClick) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(spacing.space16),
            )
        }
    }
}

@Composable
private fun ReceiptCameraPreview(
    cameraController: LifecycleCameraController,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier.background(SetryTheme.colors.bgInverse),
        factory = { context ->
            PreviewView(context).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
                controller = cameraController
            }
        },
    )
}

@Composable
private fun ReceiptScanErrorOverlay(
    message: String,
    primaryActionLabel: String,
    onTryAgain: () -> Unit,
    onManualFallback: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SetryCard(modifier = modifier) {
        Text(
            text = "We couldn't read this receipt",
            style = SetryTheme.typography.sectionTitle,
            color = SetryTheme.colors.textPrimary,
        )
        SetryValidationMessage(message = message)
        Spacer(modifier = Modifier.height(SetryTheme.spacing.space4))
        SetryPrimaryButton(text = primaryActionLabel, onClick = onTryAgain)
        SetryTextButton(
            text = "Enter manually",
            onClick = onManualFallback,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
