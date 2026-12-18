package com.dps.setry.feature.expenseflow.impl.receiptscan

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dps.setry.core.camera.api.ReceiptCaptureTargetFactory
import com.dps.setry.core.camera.api.ReceiptImageReadException
import com.dps.setry.core.camera.api.ReceiptImageReadFailureReason
import com.dps.setry.core.camera.api.ReceiptImageReader
import com.dps.setry.core.camera.api.ReceiptImageSource
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.receipt.api.ReceiptDataException
import com.dps.setry.data.receipt.api.ReceiptDataFailureReason
import com.dps.setry.data.receipt.api.ReceiptRepository
import com.dps.setry.domain.receipt.api.NormalizeReceiptUseCase
import com.dps.setry.domain.receipt.api.ValidateReceiptUseCase
import kotlinx.coroutines.launch

@Composable
fun ReceiptScanRoute(
    draftRepository: ExpenseDraftRepository,
    receiptRepository: ReceiptRepository,
    receiptImageReader: ReceiptImageReader,
    receiptCaptureTargetFactory: ReceiptCaptureTargetFactory,
    normalizeReceipt: NormalizeReceiptUseCase,
    validateReceipt: ValidateReceiptUseCase,
    onBack: () -> Boolean,
    onManualEntry: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
    onProRequired: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val presenter = remember(draftRepository, receiptRepository, receiptImageReader, normalizeReceipt, validateReceipt) {
        ReceiptScanPresenter(
            draftRepository = draftRepository,
            receiptRepository = receiptRepository,
            imageReader = receiptImageReader,
            normalizeReceipt = normalizeReceipt,
            validateReceipt = validateReceipt,
        )
    }
    val cameraController = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
        }
    }
    var uiState by remember { mutableStateOf(ReceiptScanUiState()) }
    var lastFailedParseTarget by remember { mutableStateOf<ReceiptScanRetryTarget?>(null) }

    DisposableEffect(cameraController, lifecycleOwner, uiState.cameraPermissionGranted) {
        if (uiState.cameraPermissionGranted) {
            cameraController.bindToLifecycle(lifecycleOwner)
        }
        onDispose { cameraController.unbind() }
    }

    fun parseImage(uri: Uri, source: ReceiptImageSource) {
        coroutineScope.launch {
            uiState = uiState.copy(
                isParsing = true,
                errorMessage = null,
                errorPrimaryActionLabel = DEFAULT_ERROR_PRIMARY_ACTION_LABEL,
            )
            uiState = try {
                when (val result = presenter.parseImage(uri = uri, source = source)) {
                    ReceiptScanParseResult.Saved -> {
                        lastFailedParseTarget = null
                        onContinue()
                        uiState.copy(
                            isParsing = false,
                            errorPrimaryActionLabel = DEFAULT_ERROR_PRIMARY_ACTION_LABEL,
                        )
                    }
                    is ReceiptScanParseResult.Invalid -> {
                        lastFailedParseTarget = source.retryTargetFor(
                            uri = uri,
                            reason = ReceiptDataFailureReason.ParseRejected,
                        )
                        uiState.copy(
                            isParsing = false,
                            errorMessage = result.message,
                            errorPrimaryActionLabel = source.errorPrimaryActionLabel(
                                reason = ReceiptDataFailureReason.ParseRejected,
                            ),
                        )
                    }
                }
            } catch (error: ReceiptImageReadException) {
                lastFailedParseTarget = null
                uiState.copy(
                    isParsing = false,
                    errorMessage = error.toUserMessage(),
                    errorPrimaryActionLabel = source.errorPrimaryActionLabel(error.reason),
                )
            } catch (error: ReceiptDataException) {
                if (error.reason == ReceiptDataFailureReason.ProRequired) onProRequired()
                lastFailedParseTarget = source.retryTargetFor(uri = uri, reason = error.reason)
                uiState.copy(
                    isParsing = false,
                    errorMessage = error.toUserMessage(),
                    errorPrimaryActionLabel = source.errorPrimaryActionLabel(error.reason),
                )
            } catch (_: RuntimeException) {
                lastFailedParseTarget = ReceiptScanRetryTarget(uri = uri, source = source)
                uiState.copy(
                    isParsing = false,
                    errorMessage = "We couldn't read this receipt. Try again or enter it manually.",
                    errorPrimaryActionLabel = DEFAULT_ERROR_PRIMARY_ACTION_LABEL,
                )
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            parseImage(uri = uri, source = ReceiptImageSource.Gallery)
        }
    }

    fun launchGalleryPicker() {
        galleryLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }

    fun captureReceipt() {
        val target = receiptCaptureTargetFactory.createTarget()
        val outputOptions = ImageCapture.OutputFileOptions.Builder(target.file).build()
        cameraController.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    parseImage(uri = target.uri, source = ReceiptImageSource.Camera)
                }

                override fun onError(exception: ImageCaptureException) {
                    uiState = uiState.copy(
                        isParsing = false,
                        errorMessage = "Could not capture the receipt. Try again or choose from gallery.",
                    )
                }
            },
        )
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            uiState = uiState.copy(
                cameraPermissionGranted = true,
                errorMessage = null,
            )
        } else {
            uiState = uiState.copy(
                cameraPermissionGranted = false,
                errorMessage = "Camera permission is needed to scan a receipt.",
            )
        }
    }

    LaunchedEffect(cameraPermissionLauncher) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            uiState = uiState.copy(cameraPermissionGranted = true)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    ReceiptScanScreen(
        uiState = uiState,
        cameraController = cameraController,
        onEvent = { event ->
            when (event) {
                ReceiptScanUiEvent.BackClick -> onBack()
                ReceiptScanUiEvent.CaptureClick -> {
                    if (uiState.cameraPermissionGranted) {
                        captureReceipt()
                    }
                }
                ReceiptScanUiEvent.GalleryClick -> {
                    launchGalleryPicker()
                }
                ReceiptScanUiEvent.TryAgainClick -> {
                    val retryTarget = lastFailedParseTarget
                    if (retryTarget != null) {
                        parseImage(uri = retryTarget.uri, source = retryTarget.source)
                    } else if (uiState.errorPrimaryActionLabel == GALLERY_ERROR_PRIMARY_ACTION_LABEL) {
                        launchGalleryPicker()
                    } else {
                        uiState = uiState.copy(errorMessage = null)
                    }
                }
                ReceiptScanUiEvent.ManualFallbackClick -> onManualEntry()
            }
        },
        modifier = modifier,
    )
}

private data class ReceiptScanRetryTarget(
    val uri: Uri,
    val source: ReceiptImageSource,
)

private fun ReceiptImageSource.retryTargetFor(
    uri: Uri,
    reason: ReceiptDataFailureReason,
): ReceiptScanRetryTarget? = when (reason) {
    ReceiptDataFailureReason.Connection,
    ReceiptDataFailureReason.Timeout,
    ReceiptDataFailureReason.Unknown,
    -> ReceiptScanRetryTarget(uri = uri, source = this)
    ReceiptDataFailureReason.ParseRejected,
    -> if (this == ReceiptImageSource.Gallery) {
        null
    } else {
        ReceiptScanRetryTarget(uri = uri, source = this)
    }
    ReceiptDataFailureReason.UnsupportedImage,
    ReceiptDataFailureReason.ImageTooLarge,
    ReceiptDataFailureReason.ProRequired,
    -> null
}

private fun ReceiptImageSource.errorPrimaryActionLabel(reason: ReceiptDataFailureReason): String = when (reason) {
    ReceiptDataFailureReason.ParseRejected,
    ReceiptDataFailureReason.UnsupportedImage,
    ReceiptDataFailureReason.ImageTooLarge,
    -> if (this == ReceiptImageSource.Gallery) {
        GALLERY_ERROR_PRIMARY_ACTION_LABEL
    } else {
        DEFAULT_ERROR_PRIMARY_ACTION_LABEL
    }
    ReceiptDataFailureReason.Connection,
    ReceiptDataFailureReason.Timeout,
    ReceiptDataFailureReason.Unknown,
    ReceiptDataFailureReason.ProRequired,
    -> DEFAULT_ERROR_PRIMARY_ACTION_LABEL
}

private fun ReceiptImageSource.errorPrimaryActionLabel(reason: ReceiptImageReadFailureReason): String = when (reason) {
    ReceiptImageReadFailureReason.CannotOpenImage,
    ReceiptImageReadFailureReason.UnsupportedImage,
    ReceiptImageReadFailureReason.ImageTooLarge,
    -> if (this == ReceiptImageSource.Gallery) {
        GALLERY_ERROR_PRIMARY_ACTION_LABEL
    } else {
        DEFAULT_ERROR_PRIMARY_ACTION_LABEL
    }
}

private fun ReceiptDataException.toUserMessage(): String = when (reason) {
    ReceiptDataFailureReason.Connection -> "No internet connection. Check your connection and try again."
    ReceiptDataFailureReason.Timeout -> "Receipt parsing took too long. Try again with a clearer image."
    ReceiptDataFailureReason.ParseRejected -> "The receipt text was hard to read. Choose a clearer photo or enter it manually."
    ReceiptDataFailureReason.UnsupportedImage -> "That image format is not supported. Choose a JPEG or PNG receipt photo."
    ReceiptDataFailureReason.ImageTooLarge -> "That image is too large to upload. Choose a smaller receipt photo or crop it first."
    ReceiptDataFailureReason.Unknown -> "We couldn't read this receipt. Try again or enter it manually."
    ReceiptDataFailureReason.ProRequired -> "Receipt scan is part of Split Pay PRO. You can still type the items."
}

private fun ReceiptImageReadException.toUserMessage(): String = when (reason) {
    ReceiptImageReadFailureReason.CannotOpenImage -> "We couldn't open that image. Choose another photo or enter it manually."
    ReceiptImageReadFailureReason.UnsupportedImage -> "That image format could not be prepared. Choose a JPEG or PNG receipt photo."
    ReceiptImageReadFailureReason.ImageTooLarge -> "That image is too large to upload. Choose a smaller receipt photo or crop it first."
}

private const val DEFAULT_ERROR_PRIMARY_ACTION_LABEL = "Try again"
private const val GALLERY_ERROR_PRIMARY_ACTION_LABEL = "Choose another photo"
