package com.gymcore.app.billing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionVerifierTest {

    @Test
    fun acceptsActiveAndGracePeriodServerResponses() {
        val activeJson = """
            {
              "valid": true,
              "active": true,
              "expiryTimeMillis": 1893456000000,
              "subscriptionState": "SUBSCRIPTION_STATE_ACTIVE",
              "productId": "gymcore_pro_monthly"
            }
        """.trimIndent()

        val outcome = SubscriptionVerifier.verifyWithServer(
            workerBaseUrl = "https://gymcore-links.gymcore-app.workers.dev",
            packageName = "com.gymcore.app",
            purchaseToken = "tok_123",
            productId = "gymcore_pro_monthly",
            firebaseIdToken = "id_tok",
            transport = { _, _, _ -> 200 to activeJson }
        )

        assertTrue(outcome is SubscriptionVerifier.VerificationOutcome.VerifiedActive)
        val verified = outcome as SubscriptionVerifier.VerificationOutcome.VerifiedActive
        assertEquals(1893456000000L, verified.response.expiryTimeMillis)
        assertEquals("SUBSCRIPTION_STATE_ACTIVE", verified.response.subscriptionState)

        val graceJson = """
            {
              "valid": true,
              "active": true,
              "expiryTimeMillis": 1893456000000,
              "subscriptionState": "SUBSCRIPTION_STATE_IN_GRACE_PERIOD",
              "productId": "gymcore_pro_yearly"
            }
        """.trimIndent()
        val graceOutcome = SubscriptionVerifier.parseServerResponse(200, graceJson)
        assertTrue(graceOutcome is SubscriptionVerifier.VerificationOutcome.VerifiedActive)
    }

    @Test
    fun revokesWhenServerReportsExpiredOrInvalid() {
        val expiredJson = """
            {
              "valid": true,
              "active": false,
              "expiryTimeMillis": 1700000000000,
              "subscriptionState": "SUBSCRIPTION_STATE_EXPIRED",
              "productId": "gymcore_pro_monthly"
            }
        """.trimIndent()

        val outcome = SubscriptionVerifier.verifyWithServer(
            workerBaseUrl = "https://gymcore-links.gymcore-app.workers.dev",
            packageName = "com.gymcore.app",
            purchaseToken = "tok_expired",
            productId = "gymcore_pro_monthly",
            firebaseIdToken = null,
            transport = { _, _, _ -> 200 to expiredJson }
        )

        assertTrue(outcome is SubscriptionVerifier.VerificationOutcome.RevokedOrExpired)
    }

    @Test
    fun respectsOfflineGraceWindowBeforeExpiryAndRevokesAfterExpiry() {
        val now = 1_750_000_000_000L
        val futureExpiry = now + 86_400_000L
        val pastExpiry = now - 60_000L

        assertTrue(
            SubscriptionVerifier.isWithinOfflineGrace(
                locallyEntitled = true,
                expiryTimeMillis = futureExpiry,
                lastVerifiedAtMs = now - 3_600_000L,
                nowMs = now
            )
        )
        assertFalse(
            SubscriptionVerifier.isWithinOfflineGrace(
                locallyEntitled = true,
                expiryTimeMillis = pastExpiry,
                lastVerifiedAtMs = now - 3_600_000L,
                nowMs = now
            )
        )
        assertFalse(
            SubscriptionVerifier.isWithinOfflineGrace(
                locallyEntitled = false,
                expiryTimeMillis = futureExpiry,
                lastVerifiedAtMs = now,
                nowMs = now
            )
        )

        // Network failure must return Unavailable so BillingManager falls back to offline grace
        val offlineOutcome = SubscriptionVerifier.verifyWithServer(
            workerBaseUrl = "https://gymcore-links.gymcore-app.workers.dev",
            packageName = "com.gymcore.app",
            purchaseToken = "tok_offline",
            productId = "gymcore_pro_monthly",
            firebaseIdToken = null,
            transport = { _, _, _ -> throw java.io.IOException("No internet connection") }
        )
        assertTrue(offlineOutcome is SubscriptionVerifier.VerificationOutcome.Unavailable)
    }
}
