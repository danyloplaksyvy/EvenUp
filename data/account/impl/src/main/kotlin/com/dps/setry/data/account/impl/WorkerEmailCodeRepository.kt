package com.dps.setry.data.account.impl

import com.dps.setry.core.auth.api.AppAttestationResult
import com.dps.setry.core.auth.api.AppAttestationTokenProvider
import com.dps.setry.core.network.api.WorkerApiClient
import com.dps.setry.core.network.api.WorkerApiResult
import com.dps.setry.core.network.api.WorkerNetworkError
import com.dps.setry.data.account.api.EmailCodeRepository
import com.dps.setry.data.account.api.EmailCodeSendResult
import com.dps.setry.data.account.api.EmailCodeVerifyResult
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Calls `POST /v2/auth/email-code` and `POST /v2/auth/email-code/verify`. There is no Firebase
 * session yet, so the requests carry only the App Check token.
 */
class WorkerEmailCodeRepository(
    private val client: WorkerApiClient,
    private val appAttestation: AppAttestationTokenProvider,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : EmailCodeRepository {
    override suspend fun sendCode(email: String): EmailCodeSendResult {
        val body = json.encodeToString(SendRequest.serializer(), SendRequest(email))
        return when (val result = client.postJson(START_PATH, body, appCheckHeaders())) {
            is WorkerApiResult.Success -> {
                val response = result.response
                if (!response.isSuccessful) return sendFailure(response.statusCode, response.body)
                val sent = runCatching { json.decodeFromString(SendResponse.serializer(), response.body) }.getOrNull()
                EmailCodeSendResult.Sent(sent?.resendAfterSeconds ?: DEFAULT_RESEND_AFTER_SECONDS)
            }
            is WorkerApiResult.Failure -> when (val error = result.error) {
                is WorkerNetworkError.HttpFailure -> sendFailure(error.statusCode, error.body)
                WorkerNetworkError.ConnectionFailed, WorkerNetworkError.Timeout -> EmailCodeSendResult.Network
                else -> EmailCodeSendResult.Unavailable
            }
        }
    }

    override suspend fun verifyCode(email: String, code: String): EmailCodeVerifyResult {
        val body = json.encodeToString(VerifyRequest.serializer(), VerifyRequest(email, code))
        return when (val result = client.postJson(VERIFY_PATH, body, appCheckHeaders())) {
            is WorkerApiResult.Success -> {
                val response = result.response
                if (!response.isSuccessful) return verifyFailure(response.statusCode, response.body)
                val token = runCatching { json.decodeFromString(VerifyResponse.serializer(), response.body) }
                    .getOrNull()?.customToken
                if (token.isNullOrBlank()) EmailCodeVerifyResult.Unavailable else EmailCodeVerifyResult.Verified(token)
            }
            is WorkerApiResult.Failure -> when (val error = result.error) {
                is WorkerNetworkError.HttpFailure -> verifyFailure(error.statusCode, error.body)
                WorkerNetworkError.ConnectionFailed, WorkerNetworkError.Timeout -> EmailCodeVerifyResult.Network
                else -> EmailCodeVerifyResult.Unavailable
            }
        }
    }

    private suspend fun appCheckHeaders(): Map<String, String> =
        when (val token = appAttestation.getToken()) {
            is AppAttestationResult.Available -> mapOf(APP_CHECK_HEADER to token.token)
            is AppAttestationResult.Unavailable -> emptyMap()
        }

    private fun sendFailure(status: Int, body: String): EmailCodeSendResult =
        when (errorCode(body)) {
            "INVALID_EMAIL" -> EmailCodeSendResult.InvalidEmail
            "RATE_LIMITED" -> EmailCodeSendResult.TooManyRequests
            else -> if (status == 429) EmailCodeSendResult.TooManyRequests else EmailCodeSendResult.Unavailable
        }

    private fun verifyFailure(status: Int, body: String): EmailCodeVerifyResult {
        val error = errorObject(body)
        return when (error?.get("code")?.jsonPrimitive?.contentOrNull) {
            "EMAIL_CODE_INVALID" -> EmailCodeVerifyResult.WrongCode(
                error["details"]?.jsonObject?.get("attemptsLeft")?.jsonPrimitive?.intOrNull ?: 0,
            )
            "EMAIL_CODE_EXPIRED" -> EmailCodeVerifyResult.Expired
            "RATE_LIMITED" -> EmailCodeVerifyResult.TooManyRequests
            else -> if (status == 429) EmailCodeVerifyResult.TooManyRequests else EmailCodeVerifyResult.Unavailable
        }
    }

    private fun errorCode(body: String): String? = errorObject(body)?.get("code")?.jsonPrimitive?.contentOrNull

    private fun errorObject(body: String): JsonObject? =
        runCatching { json.parseToJsonElement(body).jsonObject["error"]?.jsonObject }.getOrNull()

    @Serializable
    private data class SendRequest(val email: String)

    @Serializable
    private data class SendResponse(val resendAfterSeconds: Int? = null)

    @Serializable
    private data class VerifyRequest(val email: String, val code: String)

    @Serializable
    private data class VerifyResponse(val customToken: String? = null)

    private companion object {
        const val START_PATH = "/v2/auth/email-code"
        const val VERIFY_PATH = "/v2/auth/email-code/verify"
        const val APP_CHECK_HEADER = "X-Firebase-AppCheck"
        const val DEFAULT_RESEND_AFTER_SECONDS = 60
    }
}
