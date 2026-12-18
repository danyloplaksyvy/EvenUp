package com.dps.setry.data.account.api

/** Email + 6-digit code sign-in through the Worker (Redesign v2 Phase 6.1). */
interface EmailCodeRepository {
    suspend fun sendCode(email: String): EmailCodeSendResult

    suspend fun verifyCode(email: String, code: String): EmailCodeVerifyResult
}

sealed interface EmailCodeSendResult {
    /** A code is on its way; a new one can be asked for after [resendAfterSeconds]. */
    data class Sent(val resendAfterSeconds: Int) : EmailCodeSendResult

    data object InvalidEmail : EmailCodeSendResult

    data object TooManyRequests : EmailCodeSendResult

    data object Unavailable : EmailCodeSendResult

    data object Network : EmailCodeSendResult
}

sealed interface EmailCodeVerifyResult {
    /** A Firebase custom token for the account with this address. */
    data class Verified(val customToken: String) : EmailCodeVerifyResult

    data class WrongCode(val attemptsLeft: Int) : EmailCodeVerifyResult

    /** Expired, already used, or out of tries: a new code is needed. */
    data object Expired : EmailCodeVerifyResult

    data object TooManyRequests : EmailCodeVerifyResult

    data object Unavailable : EmailCodeVerifyResult

    data object Network : EmailCodeVerifyResult
}
