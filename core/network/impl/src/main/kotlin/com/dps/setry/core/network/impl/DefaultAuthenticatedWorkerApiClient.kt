package com.dps.setry.core.network.impl

import android.util.Log
import com.dps.setry.core.auth.api.AppAttestationResult
import com.dps.setry.core.auth.api.AppAttestationTokenProvider
import com.dps.setry.core.auth.api.AuthTokenProvider
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.core.network.api.WorkerBinaryResult
import com.dps.setry.core.network.api.WorkerApiClient
import com.dps.setry.core.network.api.WorkerApiResult
import com.dps.setry.core.network.api.WorkerNetworkError
import java.util.UUID

class DefaultAuthenticatedWorkerApiClient(
    private val delegate: WorkerApiClient,
    private val authTokenProvider: AuthTokenProvider,
    private val appAttestationTokenProvider: AppAttestationTokenProvider,
) : AuthenticatedWorkerApiClient {
    override suspend fun getBinary(path: String): WorkerBinaryResult {
        val requestId = "android-${UUID.randomUUID()}"
        val first = executeBinary(path, requestId, false)
        return if (first.isUnauthorized()) executeBinary(path, requestId, true) else first
    }

    override suspend fun get(
        path: String,
        forceCredentialRefresh: Boolean,
    ): WorkerApiResult {
        val requestId = "android-${UUID.randomUUID()}"
        val first = executeJson(
            method = "GET",
            path = path,
            body = null,
            requestId = requestId,
            forceRefresh = forceCredentialRefresh,
            additionalHeaders = emptyMap(),
        )
        return if (!forceCredentialRefresh && first.result.isUnauthorized()) {
            executeJson("GET", path, null, requestId, true, emptyMap()).result
        } else {
            first.result
        }
    }

    override suspend fun sendJson(
        method: String,
        path: String,
        body: String?,
        headers: Map<String, String>,
    ): WorkerApiResult {
        val requestId = headers["X-Request-Id"] ?: "android-${UUID.randomUUID()}"
        val first = executeJson(method, path, body, requestId, false, headers)
        return if (first.result.isUnauthorized()) {
            executeJson(method, path, body, requestId, true, headers).result
        } else {
            first.result
        }
    }

    override suspend fun sendBytes(
        method: String,
        path: String,
        body: ByteArray,
        contentType: String,
        headers: Map<String, String>,
    ): WorkerApiResult {
        val requestId = headers["X-Request-Id"] ?: "android-${UUID.randomUUID()}"
        val first = executeBytes(method, path, body, contentType, requestId, false, headers)
        return if (first.result.isUnauthorized()) {
            executeBytes(method, path, body, contentType, requestId, true, headers).result
        } else {
            first.result
        }
    }

    private suspend fun executeJson(
        method: String,
        path: String,
        body: String?,
        requestId: String,
        forceRefresh: Boolean,
        additionalHeaders: Map<String, String>,
    ): Execution {
        val prepared = prepareHeaders(path, requestId, forceRefresh, additionalHeaders)
            ?: return missingIdentity(path, requestId, forceRefresh)
        val result = delegate.requestJson(method, path, body, prepared.headers)
        logResult(path, requestId, result, prepared, forceRefresh)
        return Execution(result)
    }

    private suspend fun executeBytes(
        method: String,
        path: String,
        body: ByteArray,
        contentType: String,
        requestId: String,
        forceRefresh: Boolean,
        additionalHeaders: Map<String, String>,
    ): Execution {
        val prepared = prepareHeaders(path, requestId, forceRefresh, additionalHeaders)
            ?: return missingIdentity(path, requestId, forceRefresh)
        val result = delegate.requestBytes(method, path, body, contentType, prepared.headers)
        logResult(path, requestId, result, prepared, forceRefresh)
        return Execution(result)
    }

    private suspend fun executeBinary(
        path: String,
        requestId: String,
        forceRefresh: Boolean,
    ): WorkerBinaryResult {
        val prepared = prepareHeaders(path, requestId, forceRefresh, emptyMap())
            ?: return WorkerBinaryResult.Failure(
                WorkerNetworkError.HttpFailure(401, """{"error":{"code":"AUTH_TOKEN_UNAVAILABLE"}}"""),
            )
        val result = delegate.getBinary(path, prepared.headers)
        val status = when (result) {
            is WorkerBinaryResult.Success -> result.response.statusCode
            is WorkerBinaryResult.Failure -> (result.error as? WorkerNetworkError.HttpFailure)?.statusCode
        }
        logSafe(
            "response requestId=$requestId workerRequestId=$requestId route=${safeRoute(path)} " +
                "status=${status ?: "network"} code=${if (result is WorkerBinaryResult.Success) "none" else "AVATAR_UNAVAILABLE"} " +
                "idToken=true appCheck=${prepared.appAttestation is AppAttestationResult.Available} " +
                "appCheckResult=${prepared.appAttestation.safeCode()} forcedRefresh=$forceRefresh",
            warning = result is WorkerBinaryResult.Failure,
        )
        return result
    }

    private suspend fun prepareHeaders(
        path: String,
        requestId: String,
        forceRefresh: Boolean,
        additionalHeaders: Map<String, String>,
    ): PreparedHeaders? {
        val idToken = authTokenProvider.getIdToken(forceRefresh) ?: return null
        val appAttestation = appAttestationTokenProvider.getToken(forceRefresh)
        val headers = buildMap {
            putAll(additionalHeaders)
            put("Authorization", "Bearer $idToken")
            put("X-Request-Id", requestId)
            if (appAttestation is AppAttestationResult.Available) {
                put("X-Firebase-AppCheck", appAttestation.token)
            }
        }
        logSafe(
            "request requestId=$requestId route=${safeRoute(path)} status=pending " +
                "idToken=true appCheck=${appAttestation is AppAttestationResult.Available} " +
                "appCheckResult=${appAttestation.safeCode()} forcedRefresh=$forceRefresh",
        )
        return PreparedHeaders(headers, appAttestation)
    }

    private fun missingIdentity(path: String, requestId: String, forceRefresh: Boolean): Execution {
        logSafe(
            "request requestId=$requestId route=${safeRoute(path)} status=401 code=AUTH_TOKEN_UNAVAILABLE " +
                "idToken=false appCheck=false forcedRefresh=$forceRefresh",
            warning = true,
        )
        return Execution(
            WorkerApiResult.Failure(
                WorkerNetworkError.HttpFailure(
                    401,
                    """{"error":{"code":"AUTH_TOKEN_UNAVAILABLE","message":"Sign in with Google to continue."},"requestId":"$requestId"}""",
                ),
            ),
        )
    }

    private fun logResult(
        path: String,
        requestId: String,
        result: WorkerApiResult,
        prepared: PreparedHeaders,
        forceRefresh: Boolean,
    ) {
        val status = result.statusCode()
        val (code, workerRequestId) = result.safeErrorMetadata()
        logSafe(
            "response requestId=$requestId workerRequestId=${workerRequestId ?: requestId} " +
                "route=${safeRoute(path)} status=${status ?: "network"} code=${code ?: "none"} " +
                "idToken=true appCheck=${prepared.appAttestation is AppAttestationResult.Available} " +
                "appCheckResult=${prepared.appAttestation.safeCode()} forcedRefresh=$forceRefresh",
            warning = result is WorkerApiResult.Failure,
        )
    }

    private data class PreparedHeaders(
        val headers: Map<String, String>,
        val appAttestation: AppAttestationResult,
    )

    private data class Execution(val result: WorkerApiResult)

    companion object {
        const val TAG = "SetryAuthNetwork"
        val ERROR_CODE = Regex(""""code"\s*:\s*"([A-Z0-9_]+)"""")
        val REQUEST_ID = Regex(""""requestId"\s*:\s*"([A-Za-z0-9._:-]{1,128})"""")

        fun safeRoute(path: String): String =
            path.takeIf { it.matches(Regex("^/[A-Za-z0-9/_-]{1,120}$")) } ?: "invalid"

        fun logSafe(message: String, warning: Boolean = false) {
            runCatching {
                if (warning) Log.w(TAG, message) else Log.i(TAG, message)
            }
        }
    }
}

private fun AppAttestationResult.safeCode(): String = when (this) {
    is AppAttestationResult.Available -> "AVAILABLE"
    is AppAttestationResult.Unavailable -> reason.name
}

private fun WorkerApiResult.isUnauthorized(): Boolean =
    (this as? WorkerApiResult.Failure)
        ?.error
        ?.let { it as? WorkerNetworkError.HttpFailure }
        ?.statusCode == 401

private fun WorkerBinaryResult.isUnauthorized(): Boolean =
    (this as? WorkerBinaryResult.Failure)
        ?.error
        ?.let { it as? WorkerNetworkError.HttpFailure }
        ?.statusCode == 401

private fun WorkerApiResult.statusCode(): Int? = when (this) {
    is WorkerApiResult.Success -> response.statusCode
    is WorkerApiResult.Failure -> (error as? WorkerNetworkError.HttpFailure)?.statusCode
}

private fun WorkerApiResult.safeErrorMetadata(): Pair<String?, String?> {
    val body = (this as? WorkerApiResult.Failure)
        ?.error
        ?.let { it as? WorkerNetworkError.HttpFailure }
        ?.body
        ?: return null to null
    return DefaultAuthenticatedWorkerApiClient.ERROR_CODE.find(body)?.groupValues?.get(1) to
        DefaultAuthenticatedWorkerApiClient.REQUEST_ID.find(body)?.groupValues?.get(1)
}
