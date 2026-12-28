package com.gymcore.app.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class FirebaseSyncLifecycleTest {

    @Test
    fun syncLifecycleGateReleasesLockAndInvokesCallbackOnceOnSuccess() {
        val gate = FirebaseSyncManager.SyncLifecycleGate()
        val callbackCount = AtomicInteger(0)
        val captured = AtomicReference<Throwable?>()

        gate.runProtected(
            { /* simulate work */ },
            { err ->
                callbackCount.incrementAndGet()
                captured.set(err)
            }
        )

        assertFalse(gate.isSyncing)
        assertEquals(1, callbackCount.get())
        assertNull(captured.get())
    }

    @Test
    fun syncLifecycleGateNeverRemainsStuckAfterExceptionOrError() {
        val gate = FirebaseSyncManager.SyncLifecycleGate()
        val callbackCount = AtomicInteger(0)
        val captured = AtomicReference<Throwable?>()

        gate.runProtected(
            { throw IllegalStateException("Firestore PERMISSION_DENIED") },
            { err ->
                callbackCount.incrementAndGet()
                captured.set(err)
            }
        )

        assertFalse(gate.isSyncing)
        assertEquals(1, callbackCount.get())
        assertNotNull(captured.get())
        assertEquals(
            FirebaseSyncManager.SyncErrorReason.PERMISSION_DENIED,
            FirebaseSyncManager.classifyError(captured.get())
        )

        // Must be able to run again immediately after failure
        gate.runProtected(
            { throw AssertionError("Simulated fatal error") },
            { err ->
                callbackCount.incrementAndGet()
                captured.set(err)
            }
        )

        assertFalse(gate.isSyncing)
        assertEquals(2, callbackCount.get())
        assertNotNull(captured.get())
    }

    @Test
    fun classifiesOfflineTimeoutAuthPermissionAndProErrorsAccurately() {
        assertEquals(
            FirebaseSyncManager.SyncErrorReason.OFFLINE,
            FirebaseSyncManager.classifyError(
                FirebaseSyncManager.SyncException(
                    FirebaseSyncManager.SyncErrorReason.OFFLINE, "offline"
                )
            )
        )
        assertEquals(
            FirebaseSyncManager.SyncErrorReason.TIMEOUT,
            FirebaseSyncManager.classifyError(TimeoutException("timed out"))
        )
        assertEquals(
            FirebaseSyncManager.SyncErrorReason.PERMISSION_DENIED,
            FirebaseSyncManager.classifyError(RuntimeException("Missing or insufficient permissions"))
        )
        assertEquals(
            FirebaseSyncManager.SyncErrorReason.UNAUTHENTICATED,
            FirebaseSyncManager.classifyError(RuntimeException("UNAUTHENTICATED token expired"))
        )
        assertEquals(
            FirebaseSyncManager.SyncErrorReason.PRO_REQUIRED,
            FirebaseSyncManager.classifyError(
                FirebaseSyncManager.SyncException(
                    FirebaseSyncManager.SyncErrorReason.PRO_REQUIRED, "pro required"
                )
            )
        )
        assertEquals(
            FirebaseSyncManager.SyncErrorReason.UNKNOWN,
            FirebaseSyncManager.classifyError(RuntimeException("generic failure"))
        )
    }

    @Test
    fun accountDeletionAbortsAuthDeleteWhenCloudDeleteFails() {
        val coordinator = FirebaseSyncManager.AccountDeletionCoordinator()
        val authDeleteCalled = AtomicInteger(0)
        val resultRef = AtomicReference<FirebaseSyncManager.AccountDeletionResult?>()

        coordinator.execute(
            deleteCloudData = { done -> done(RuntimeException("Firestore PERMISSION_DENIED")) },
            deleteAuthAccount = { done ->
                authDeleteCalled.incrementAndGet()
                done(null)
            },
            onComplete = { resultRef.set(it) }
        )

        assertEquals("Auth account must NOT be deleted if cloud delete fails", 0, authDeleteCalled.get())
        val result = resultRef.get()
        assertNotNull(result)
        assertEquals(
            FirebaseSyncManager.AccountDeletionResult.CloudDeleteFailed::class.java,
            result!!.javaClass
        )
    }

    @Test
    fun accountDeletionHandlesRecentLoginRequiredAndSuccess() {
        val coordinator = FirebaseSyncManager.AccountDeletionCoordinator()
        val reauthResult = AtomicReference<FirebaseSyncManager.AccountDeletionResult?>()

        coordinator.execute(
            deleteCloudData = { done -> done(null) },
            deleteAuthAccount = { done -> done(RuntimeException("RECENT_LOGIN_REQUIRED")) },
            onComplete = { reauthResult.set(it) }
        )
        assertEquals(
            FirebaseSyncManager.AccountDeletionResult.RecentLoginRequired::class.java,
            reauthResult.get()!!.javaClass
        )

        val okResult = AtomicReference<FirebaseSyncManager.AccountDeletionResult?>()
        coordinator.execute(
            deleteCloudData = { done -> done(null) },
            deleteAuthAccount = { done -> done(null) },
            onComplete = { okResult.set(it) }
        )
        assertEquals(FirebaseSyncManager.AccountDeletionResult.Success, okResult.get())
    }
}
