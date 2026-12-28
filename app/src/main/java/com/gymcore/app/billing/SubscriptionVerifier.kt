package com.gymcore.app.billing

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Pure, JVM-testable client and offline-grace evaluator for server-side Google Play
 * subscription verification (`POST /api/verify-subscription` on the Cloudflare Worker).
 */
object SubscriptionVerifier {

    const val DEFAULT_OFFLINE_GRACE_MS = 72L * 60L * 60L * 1000L

    data class VerificationResponse(
        val valid: Boolean,
        val active: Boolean,
        val expiryTimeMillis: Long,
        val subscriptionState: String,
        val productId: String
    )

    sealed interface VerificationOutcome {
        data class VerifiedActive(val response: VerificationResponse) : VerificationOutcome
        data class RevokedOrExpired(val response: VerificationResponse) : VerificationOutcome
        data class Unavailable(val reason: String) : VerificationOutcome
    }

    fun interface HttpPostTransport {
        fun postJson(url: String, jsonBody: String, bearerToken: String?): Pair<Int, String>
    }

    @JvmStatic
    fun parseServerResponse(httpStatus: Int, responseBody: String): VerificationOutcome {
        if (httpStatus !in 200..299) {
            return VerificationOutcome.Unavailable("HTTP $httpStatus")
        }
        return try {
            val json = JSONObject(responseBody)
            val valid = json.optBoolean("valid", false)
            val active = json.optBoolean("active", false)
            val expiry = json.optLong("expiryTimeMillis", 0L).coerceAtLeast(0L)
            val state = json.optString("subscriptionState", "")
            val productId = json.optString("productId", "")
            val resp = VerificationResponse(valid, active, expiry, state, productId)
            if (valid && active) {
                VerificationOutcome.VerifiedActive(resp)
            } else {
                VerificationOutcome.RevokedOrExpired(resp)
            }
        } catch (e: Exception) {
            VerificationOutcome.Unavailable("Invalid server JSON: ${e.message}")
        }
    }

    @JvmStatic
    fun verifyWithServer(
        workerBaseUrl: String,
        packageName: String,
        purchaseToken: String,
        productId: String,
        firebaseIdToken: String?,
        transport: HttpPostTransport = DEFAULT_HTTP_TRANSPORT
    ): VerificationOutcome {
        if (workerBaseUrl.isBlank() || purchaseToken.isBlank() || packageName.isBlank()) {
            return VerificationOutcome.Unavailable("Missing verification parameters")
        }
        val endpoint = workerBaseUrl.trimEnd('/') + "/api/verify-subscription"
        val payload = JSONObject().apply {
            put("packageName", packageName)
            put("purchaseToken", purchaseToken)
            put("productId", productId)
        }.toString()

        return try {
            val (code, body) = transport.postJson(endpoint, payload, firebaseIdToken)
            parseServerResponse(code, body)
        } catch (e: Exception) {
            VerificationOutcome.Unavailable(e.message ?: "Network error")
        }
    }

    /**
     * Evaluates whether a locally cached Pro subscription remains valid when the device is
     * offline (e.g., inside a gym without signal):
     * - If `expiryTimeMillis > 0`, allows access strictly while `nowMs < expiryTimeMillis`.
     * - Otherwise falls back to a bounded 72h grace window from `lastVerifiedAtMs`.
     */
    @JvmStatic
    fun isWithinOfflineGrace(
        locallyEntitled: Boolean,
        expiryTimeMillis: Long,
        lastVerifiedAtMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!locallyEntitled) return false
        if (expiryTimeMillis > 0L) {
            return nowMs < expiryTimeMillis
        }
        if (lastVerifiedAtMs > 0L) {
            return (nowMs - lastVerifiedAtMs) in 0L..DEFAULT_OFFLINE_GRACE_MS
        }
        return true
    }

    private val DEFAULT_HTTP_TRANSPORT = HttpPostTransport { endpoint, jsonBody, bearerToken ->
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8_000
            readTimeout = 10_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (!bearerToken.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $bearerToken")
            }
        }
        try {
            OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
                writer.write(jsonBody)
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { s ->
                BufferedReader(InputStreamReader(s, StandardCharsets.UTF_8)).readText()
            }.orEmpty()
            code to body
        } finally {
            conn.disconnect()
        }
    }
}
