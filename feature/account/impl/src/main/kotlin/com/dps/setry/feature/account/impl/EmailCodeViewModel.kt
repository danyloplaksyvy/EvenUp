package com.dps.setry.feature.account.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dps.setry.core.auth.api.AuthResult
import com.dps.setry.core.auth.api.CustomTokenAuthenticator
import com.dps.setry.data.account.api.EmailCodeRepository
import com.dps.setry.data.account.api.EmailCodeSendResult
import com.dps.setry.data.account.api.EmailCodeVerifyResult
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.ResolveAccountSessionUseCase
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What went wrong with an email code, in the words the screens show. */
enum class EmailCodeProblem {
    InvalidEmail, WrongCode, Expired, TooManyRequests, Unavailable, Network, SignInFailed,
}

data class EmailCodeUiState(
    val email: String = "",
    val code: String = "",
    val isBusy: Boolean = false,
    val problem: EmailCodeProblem? = null,
    /** Seconds until a new code can be asked for; 0 means now. */
    val resendInSeconds: Int = 0,
) {
    val canSendCode: Boolean get() = !isBusy && email.trim().let { it.contains('@') && it.length >= MINIMUM_EMAIL_LENGTH }
    val canResend: Boolean get() = !isBusy && resendInSeconds == 0
    val codeIsWrong: Boolean get() = problem == EmailCodeProblem.WrongCode || problem == EmailCodeProblem.Expired

    private companion object {
        const val MINIMUM_EMAIL_LENGTH = 5
    }
}

/**
 * Email + 6-digit code sign-in (Figma 05, 06 and 06b): send a code, enter it on the keypad,
 * then sign in to Firebase with the custom token the Worker returns for a right code.
 */
class EmailCodeViewModel(
    private val repository: EmailCodeRepository,
    private val authenticator: CustomTokenAuthenticator,
    private val resolveAccount: ResolveAccountSessionUseCase,
    initialEmail: String = "",
    initialResendInSeconds: Int = 0,
) : ViewModel() {
    private val mutableState = MutableStateFlow(EmailCodeUiState(email = initialEmail))
    val state: StateFlow<EmailCodeUiState> = mutableState.asStateFlow()
    private var countdown: Job? = null

    init {
        if (initialResendInSeconds > 0) startCountdown(initialResendInSeconds)
    }

    fun setEmail(value: String) = mutableState.update { it.copy(email = value.take(MAXIMUM_EMAIL_LENGTH), problem = null) }

    /** Sends a code to the typed address and reports the wait before a new one, when it was sent. */
    fun sendCode(onSent: (email: String, resendAfterSeconds: Int) -> Unit) {
        val email = mutableState.value.email.trim().lowercase()
        if (!mutableState.value.canSendCode) return
        viewModelScope.launch {
            mutableState.update { it.copy(isBusy = true, problem = null) }
            val result = repository.sendCode(email)
            mutableState.update { it.copy(isBusy = false, problem = result.problem()) }
            if (result is EmailCodeSendResult.Sent) onSent(email, result.resendAfterSeconds)
        }
    }

    /** Asks for a new code for the same address; the old one stops working. */
    fun resendCode() {
        if (!mutableState.value.canResend) return
        viewModelScope.launch {
            mutableState.update { it.copy(isBusy = true, problem = null, code = "") }
            val result = repository.sendCode(mutableState.value.email)
            mutableState.update { it.copy(isBusy = false, problem = result.problem()) }
            if (result is EmailCodeSendResult.Sent) startCountdown(result.resendAfterSeconds)
        }
    }

    fun typeDigit(digit: Int, onSignedIn: suspend (AccountSessionState) -> Unit) {
        val current = mutableState.value
        if (current.isBusy || digit !in 0..9) return
        // After a wrong code, the next key starts a fresh one.
        val base = if (current.codeIsWrong) "" else current.code
        if (base.length >= CODE_LENGTH) return
        val code = base + digit
        mutableState.update { it.copy(code = code, problem = if (it.codeIsWrong) null else it.problem) }
        if (code.length == CODE_LENGTH) verify(code, onSignedIn)
    }

    fun deleteDigit() = mutableState.update {
        if (it.isBusy) it else it.copy(code = if (it.codeIsWrong) "" else it.code.dropLast(1), problem = null)
    }

    private fun verify(code: String, onSignedIn: suspend (AccountSessionState) -> Unit) {
        viewModelScope.launch {
            mutableState.update { it.copy(isBusy = true, problem = null) }
            when (val result = repository.verifyCode(mutableState.value.email, code)) {
                is EmailCodeVerifyResult.Verified -> signIn(result.customToken, onSignedIn)
                is EmailCodeVerifyResult.WrongCode -> fail(
                    if (result.attemptsLeft > 0) EmailCodeProblem.WrongCode else EmailCodeProblem.Expired,
                )
                EmailCodeVerifyResult.Expired -> fail(EmailCodeProblem.Expired)
                EmailCodeVerifyResult.TooManyRequests -> fail(EmailCodeProblem.TooManyRequests, clearCode = true)
                EmailCodeVerifyResult.Unavailable -> fail(EmailCodeProblem.Unavailable, clearCode = true)
                EmailCodeVerifyResult.Network -> fail(EmailCodeProblem.Network, clearCode = true)
            }
        }
    }

    private suspend fun signIn(customToken: String, onSignedIn: suspend (AccountSessionState) -> Unit) {
        when (authenticator.authenticateWithCustomToken(customToken)) {
            is AuthResult.Success -> {
                val account = runCatching { resolveAccount.resolve(forceRefresh = true) }.getOrNull()
                mutableState.update { it.copy(isBusy = false) }
                if (account == null) fail(EmailCodeProblem.SignInFailed, clearCode = true) else onSignedIn(account)
            }
            else -> fail(EmailCodeProblem.SignInFailed, clearCode = true)
        }
    }

    private fun fail(problem: EmailCodeProblem, clearCode: Boolean = false) = mutableState.update {
        it.copy(isBusy = false, problem = problem, code = if (clearCode) "" else it.code)
    }

    private fun startCountdown(seconds: Int) {
        countdown?.cancel()
        mutableState.update { it.copy(resendInSeconds = seconds) }
        countdown = viewModelScope.launch {
            while (mutableState.value.resendInSeconds > 0) {
                delay(ONE_SECOND_MILLIS)
                mutableState.update { it.copy(resendInSeconds = (it.resendInSeconds - 1).coerceAtLeast(0)) }
            }
        }
    }

    private fun EmailCodeSendResult.problem(): EmailCodeProblem? = when (this) {
        is EmailCodeSendResult.Sent -> null
        EmailCodeSendResult.InvalidEmail -> EmailCodeProblem.InvalidEmail
        EmailCodeSendResult.TooManyRequests -> EmailCodeProblem.TooManyRequests
        EmailCodeSendResult.Unavailable -> EmailCodeProblem.Unavailable
        EmailCodeSendResult.Network -> EmailCodeProblem.Network
    }

    companion object {
        const val CODE_LENGTH = 6
        private const val MAXIMUM_EMAIL_LENGTH = 254
        private const val ONE_SECOND_MILLIS = 1_000L

        fun factory(
            repository: EmailCodeRepository,
            authenticator: CustomTokenAuthenticator,
            resolveAccount: ResolveAccountSessionUseCase,
            initialEmail: String = "",
            initialResendInSeconds: Int = 0,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                EmailCodeViewModel(repository, authenticator, resolveAccount, initialEmail, initialResendInSeconds)
            }
        }
    }
}
