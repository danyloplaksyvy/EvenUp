package com.dps.setry.feature.expenseflow.impl.receiptscan

import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.dps.setry.core.designsystem.api.SetryCard
import com.dps.setry.core.designsystem.api.SetryPrimaryButton
import com.dps.setry.core.designsystem.api.SetryTextButton
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.core.designsystem.api.SetryTopBar
import com.dps.setry.core.designsystem.api.SetryValidationMessage

@Composable
fun ReceiptScanScreen(
    uiState: ReceiptScanUiState,
    cameraController: LifecycleCameraController,
    onEvent: (ReceiptScanUiEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(SetryTheme.colors.background),
    ) {
        SetryTopBar(
            title = "Scan receipt",
            onNavigationClick = { onEvent(ReceiptScanUiEvent.BackClick) },
            navigationIcon = Icons.AutoMirrored.Filled.ArrowBack,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            ReceiptCameraPreview(
                cameraController = cameraController,
                modifier = Modifier.fillMaxSize(),
            )
            ReceiptFrameOverlay(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = SetryTheme.spacing.space24),
            )
            uiState.errorMessage?.let { message ->
                ReceiptScanErrorOverlay(
                    message = message,
                    primaryActionLabel = uiState.errorPrimaryActionLabel,
                    onTryAgain = { onEvent(ReceiptScanUiEvent.TryAgainClick) },
                    onManualFallback = { onEvent(ReceiptScanUiEvent.ManualFallbackClick) },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(SetryTheme.spacing.space16),
                )
            }
            if (uiState.isParsing) {
                ReceiptScanLoadingOverlay(modifier = Modifier.fillMaxSize())
            }
        }
        ReceiptScanActions(
            captureEnabled = uiState.captureEnabled,
            galleryEnabled = uiState.galleryEnabled,
            onCapture = { onEvent(ReceiptScanUiEvent.CaptureClick) },
            onGallery = { onEvent(ReceiptScanUiEvent.GalleryClick) },
        )
    }
}

@Composable
private fun ReceiptCameraPreview(
    cameraController: LifecycleCameraController,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier.background(SetryTheme.colors.primary),
        factory = { context ->
            PreviewView(context).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
                controller = cameraController
            }
        },
    )
}

@Composable
private fun ReceiptFrameOverlay(
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space16),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(360.dp)
                .border(
                    border = BorderStroke(2.dp, SetryTheme.colors.onPrimary),
                    shape = SetryTheme.shapes.screenCard,
                ),
        )
        Surface(
            color = SetryTheme.colors.primary.copy(alpha = 0.72f),
            contentColor = SetryTheme.colors.onPrimary,
            shape = SetryTheme.shapes.input,
        ) {
            Text(
                text = "Align receipt within the frame",
                modifier = Modifier.padding(
                    horizontal = SetryTheme.spacing.space16,
                    vertical = SetryTheme.spacing.space8,
                ),
                style = SetryTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ReceiptScanActions(
    captureEnabled: Boolean,
    galleryEnabled: Boolean,
    onCapture: () -> Unit,
    onGallery: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = SetryTheme.colors.background,
        contentColor = SetryTheme.colors.textPrimary,
        border = BorderStroke(1.dp, SetryTheme.colors.divider),
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(SetryTheme.spacing.space16),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
        ) {
            Surface(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .clickable(enabled = captureEnabled, onClick = onCapture),
                shape = CircleShape,
                color = if (captureEnabled) SetryTheme.colors.primary else SetryTheme.colors.surface,
                contentColor = if (captureEnabled) SetryTheme.colors.onPrimary else SetryTheme.colors.textTertiary,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.CameraAlt,
                        contentDescription = "Capture receipt",
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
            OutlinedButton(
                onClick = onGallery,
                enabled = galleryEnabled,
                modifier = Modifier.fillMaxWidth(),
                shape = SetryTheme.shapes.button,
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = SetryTheme.colors.surfaceElevated,
                    contentColor = SetryTheme.colors.textPrimary,
                    disabledContainerColor = SetryTheme.colors.surface,
                    disabledContentColor = SetryTheme.colors.textTertiary,
                ),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(text = "Choose from gallery", style = SetryTheme.typography.button)
                }
            }
        }
    }
}

@Composable
private fun ReceiptScanLoadingOverlay(
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.background(SetryTheme.colors.primary.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = SetryTheme.colors.background,
            contentColor = SetryTheme.colors.textPrimary,
            shape = SetryTheme.shapes.screenCard,
        ) {
            Column(
                modifier = Modifier.padding(SetryTheme.spacing.space24),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space16),
            ) {
                CircularProgressIndicator(color = SetryTheme.colors.primary)
                Text(
                    text = "Reading receipt...",
                    style = SetryTheme.typography.body,
                    color = SetryTheme.colors.textSecondary,
                )
            }
        }
    }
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
