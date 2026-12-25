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
}
