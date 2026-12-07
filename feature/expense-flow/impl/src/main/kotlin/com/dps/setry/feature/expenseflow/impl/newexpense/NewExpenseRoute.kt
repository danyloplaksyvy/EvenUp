package com.dps.setry.feature.expenseflow.impl.newexpense

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dps.setry.core.network.api.NetworkStatus
import com.dps.setry.core.speech.api.SpeechTranscriber
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.expenseinput.api.AiExpenseInterpreter
import com.dps.setry.data.expenseinput.api.AiExpensePreferencesRepository
import com.dps.setry.data.expenseinput.api.AiExpenseSessionRepository
import com.dps.setry.data.participant.api.SavedParticipantRepository
import com.dps.setry.domain.expenseinput.api.PrepareAiExpenseUseCase
import com.dps.setry.data.account.api.PendingAuthActionRepository
import com.dps.setry.data.account.api.ProfileRepository
import com.dps.setry.domain.account.api.PendingActionState
import com.dps.setry.domain.account.api.PendingAuthAction
import com.dps.setry.domain.account.api.ProtectedActionDecision
import com.dps.setry.domain.account.api.ProtectedAuthActionType
import com.dps.setry.domain.account.api.RequireAuthenticationUseCase
import com.dps.setry.domain.account.api.ResumePendingAuthActionUseCase
import com.dps.setry.feature.account.api.AuthenticationReason
import java.util.Currency
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.launch

@Composable
fun NewExpenseRoute(
    interpreter: AiExpenseInterpreter,
    sessionRepository: AiExpenseSessionRepository,
    preferencesRepository: AiExpensePreferencesRepository,
    savedParticipantRepository: SavedParticipantRepository,
    draftRepository: ExpenseDraftRepository,
    prepareAiExpense: PrepareAiExpenseUseCase,
    speechTranscriber: SpeechTranscriber,
    networkStatus: NetworkStatus,
    requireAuthentication: RequireAuthenticationUseCase,
    pendingActions: PendingAuthActionRepository,
    profileRepository: ProfileRepository,
    resumePendingAction: ResumePendingAuthActionUseCase,
    onAuthenticationRequired: (AuthenticationReason) -> Unit,
    onProfile: () -> Unit,
    onScanReceipt: () -> Unit,
    onEnterManually: () -> Unit,
    onReviewExpense: () -> Unit,
    onReviewAllDetails: () -> Unit,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
) {
    val profile by profileRepository.observeProfile().collectAsStateWithLifecycle(initialValue = null)
    val profileAvatarBytes by produceState<ByteArray?>(
        initialValue = null,
        key1 = profile?.avatar?.revision,
    ) {
        value = if (profile?.avatar?.available == true) {
            runCatching { profileRepository.loadAvatar() }.getOrNull()
        } else {
            null
        }
    }
    val locale = Locale.getDefault()
    val localeCurrency = remember(locale) {
        runCatching { Currency.getInstance(locale).currencyCode }
            .getOrNull()
            ?.takeUnless { it == "XXX" }
            ?: "USD"
    }
    val factory = remember(
        interpreter,
        sessionRepository,
        preferencesRepository,
        savedParticipantRepository,
        draftRepository,
        prepareAiExpense,
        speechTranscriber,
        networkStatus,
        locale,
        localeCurrency,
    ) {
        NewExpenseViewModel.factory(
            interpreter = interpreter,
            sessionRepository = sessionRepository,
            preferencesRepository = preferencesRepository,
            savedParticipantRepository = savedParticipantRepository,
            draftRepository = draftRepository,
            prepareAiExpense = prepareAiExpense,
            speechTranscriber = speechTranscriber,
            networkStatus = networkStatus,
            localeTag = locale.toLanguageTag(),
            localeCurrency = localeCurrency,
        )
    }
    val viewModel: NewExpenseViewModel = viewModel(factory = factory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var executingPendingActionId by remember { mutableStateOf<String?>(null) }
    var pendingRecovery by remember { mutableStateOf<PendingActionRecovery?>(null) }
    var pendingMicTarget by remember { mutableStateOf<MicTarget?>(null) }
    val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        when (pendingMicTarget) {
            MicTarget.Description -> viewModel.startDescriptionDictation()
            MicTarget.Answer -> viewModel.startAnswerDictation()
            null -> Unit
        }
        pendingMicTarget = null
    }

    fun startMic(target: MicTarget) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            if (target == MicTarget.Description) viewModel.startDescriptionDictation() else viewModel.startAnswerDictation()
        } else {
            pendingMicTarget = target
            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun runProtectedAction(
        type: ProtectedAuthActionType,
        reason: AuthenticationReason,
        action: () -> Unit,
    ) {
        if (!AI_SIGN_IN_REQUIRED) {
            action()
            return
        }
        coroutineScope.launch {
            val pending = PendingAuthAction(
                id = UUID.randomUUID().toString(),
                type = type,
                reference = null,
                createdAtEpochMillis = System.currentTimeMillis(),
                state = PendingActionState.Pending,
            )
            when (requireAuthentication.require(pending)) {
                ProtectedActionDecision.Allowed -> action()
                is ProtectedActionDecision.AuthenticationRequired -> onAuthenticationRequired(reason)
            }
        }
    }

    suspend fun executePendingAction(pending: PendingAuthAction) {
        val claimed = resumePendingAction.claim(pending.id) ?: return
        pendingRecovery = null
        when (claimed.type) {
            ProtectedAuthActionType.SubmitAiDescription -> {
                executingPendingActionId = claimed.id
                viewModel.onEvent(NewExpenseUiEvent.SubmitDescription)
            }
            ProtectedAuthActionType.SubmitAiClarification -> {
                executingPendingActionId = claimed.id
                viewModel.onEvent(NewExpenseUiEvent.SubmitAnswer)
            }
            ProtectedAuthActionType.OpenReceiptScan -> {
                resumePendingAction.complete(claimed.id)
                onScanReceipt()
            }
        }
    }

    suspend fun recoverPendingAction(
        pending: PendingAuthAction,
        openAuthentication: Boolean,
    ) {
        when (requireAuthentication.require(pending)) {
            ProtectedActionDecision.Allowed -> executePendingAction(pending)
            is ProtectedActionDecision.AuthenticationRequired -> {
                pendingRecovery = PendingActionRecovery(
                    action = pending,
                    mode = PendingActionRecoveryMode.SignInRequired,
                )
                if (openAuthentication) {
                    onAuthenticationRequired(pending.type.authenticationReason())
                }
            }
        }
    }

    LaunchedEffect(viewModel, pendingActions) {
        if (!AI_SIGN_IN_REQUIRED) return@LaunchedEffect
        val pending = pendingActions.get() ?: return@LaunchedEffect
        if (pending.state == PendingActionState.RetryRequired) {
            pendingRecovery = PendingActionRecovery(
                action = pending,
                mode = PendingActionRecoveryMode.RetryRequired,
            )
            return@LaunchedEffect
        }
        if (pending.state == PendingActionState.Pending) {
            recoverPendingAction(pending, openAuthentication = false)
        }
    }

    LaunchedEffect(uiState.isProcessing, uiState.errorMessage, executingPendingActionId) {
        val actionId = executingPendingActionId ?: return@LaunchedEffect
        if (!uiState.isProcessing && uiState.errorMessage != null) {
            resumePendingAction.markRetryRequired(actionId)
            pendingActions.get()?.let { pending ->
                pendingRecovery = PendingActionRecovery(
                    action = pending,
                    mode = PendingActionRecoveryMode.RetryRequired,
                )
            }
            executingPendingActionId = null
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                NewExpenseEffect.OpenReview -> onReviewExpense()
                NewExpenseEffect.OpenExtractedDetails -> onReviewAllDetails()
                is NewExpenseEffect.OpenInputMode -> when (effect.mode) {
                    NewExpenseInputMode.Scan -> onScanReceipt()
                    NewExpenseInputMode.Manual -> onEnterManually()
                }
            }
            executingPendingActionId?.let {
                resumePendingAction.complete(it)
                executingPendingActionId = null
            }
        }
    }

    NewExpenseScreen(
        uiState = uiState,
        profileAvatarBytes = profileAvatarBytes,
        profileDisplayName = profile?.displayName,
        onEvent = { event ->
            when (event) {
                NewExpenseUiEvent.DescriptionMicClick -> startMic(MicTarget.Description)
                NewExpenseUiEvent.AnswerMicClick -> startMic(MicTarget.Answer)
                NewExpenseUiEvent.CloseClick -> onClose?.invoke()
                NewExpenseUiEvent.ProfileClick -> onProfile()
                NewExpenseUiEvent.SubmitDescription -> runProtectedAction(
                    ProtectedAuthActionType.SubmitAiDescription,
                    AuthenticationReason.AiDescription,
                ) { viewModel.onEvent(event) }
                NewExpenseUiEvent.SubmitAnswer -> runProtectedAction(
                    ProtectedAuthActionType.SubmitAiClarification,
                    AuthenticationReason.AiClarification,
                ) { viewModel.onEvent(event) }
                NewExpenseUiEvent.ScanReceiptClick -> runProtectedAction(
                    ProtectedAuthActionType.OpenReceiptScan,
                    AuthenticationReason.ReceiptScan,
                    onScanReceipt,
                )
                else -> viewModel.onEvent(event)
            }
        },
        modifier = modifier,
        closeEnabled = onClose != null,
        pendingRecoveryMessage = pendingRecovery?.mode?.message,
        pendingRecoveryActionLabel = pendingRecovery?.mode?.actionLabel,
        onPendingRecoveryAction = {
            pendingRecovery?.let { recovery ->
                coroutineScope.launch {
                    when (recovery.mode) {
                        PendingActionRecoveryMode.SignInRequired -> {
                            onAuthenticationRequired(recovery.action.type.authenticationReason())
                        }
                        PendingActionRecoveryMode.RetryRequired -> {
                            val reset = resumePendingAction.retry(recovery.action.id)
                                ?: return@launch
                            recoverPendingAction(reset, openAuthentication = true)
                        }
                    }
                }
            }
        },
    )
}

/**
 * TEMPORARY: AI description, clarification and receipt scan work without Google sign-in.
 * Set to true (and restore the protected Worker client in AccountModule) to bring the gate back.
 */
private const val AI_SIGN_IN_REQUIRED = false

private enum class MicTarget { Description, Answer }

private data class PendingActionRecovery(
    val action: PendingAuthAction,
    val mode: PendingActionRecoveryMode,
)

private enum class PendingActionRecoveryMode(
    val message: String,
    val actionLabel: String,
) {
    SignInRequired(
        message = "Sign in to continue the protected action saved on this device.",
        actionLabel = "Sign in to continue",
    ),
    RetryRequired(
        message = "The previous protected action was interrupted. Retry when you're ready.",
        actionLabel = "Retry protected action",
    ),
}

private fun ProtectedAuthActionType.authenticationReason(): AuthenticationReason = when (this) {
    ProtectedAuthActionType.SubmitAiDescription -> AuthenticationReason.AiDescription
    ProtectedAuthActionType.SubmitAiClarification -> AuthenticationReason.AiClarification
    ProtectedAuthActionType.OpenReceiptScan -> AuthenticationReason.ReceiptScan
}
