package com.gymcore.app.data.repository;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class FirebaseSyncLifecycleTest {

    @Test
    public void syncLifecycleGateReleasesLockAndInvokesCallbackOnceOnSuccess() {
        FirebaseSyncManager.SyncLifecycleGate gate = new FirebaseSyncManager.SyncLifecycleGate();
        AtomicInteger callbackCount = new AtomicInteger(0);
        AtomicReference<Throwable> captured = new AtomicReference<>();

        gate.runProtected(() -> {
            // simulate work
        }, err -> {
            callbackCount.incrementAndGet();
            captured.set(err);
        });

        assertFalse(gate.isSyncing());
        assertEquals(1, callbackCount.get());
        assertNull(captured.get());
    }

    @Test
    public void syncLifecycleGateNeverRemainsStuckAfterExceptionOrError() {
        FirebaseSyncManager.SyncLifecycleGate gate = new FirebaseSyncManager.SyncLifecycleGate();
        AtomicInteger callbackCount = new AtomicInteger(0);
        AtomicReference<Throwable> captured = new AtomicReference<>();

        gate.runProtected(() -> {
            throw new IllegalStateException("Firestore PERMISSION_DENIED");
        }, err -> {
            callbackCount.incrementAndGet();
            captured.set(err);
        });

        assertFalse(gate.isSyncing());
        assertEquals(1, callbackCount.get());
        assertNotNull(captured.get());
        assertEquals(FirebaseSyncManager.SyncErrorReason.PERMISSION_DENIED,
                FirebaseSyncManager.classifyError(captured.get()));

        // Must be able to run again immediately after failure
        gate.runProtected(() -> {
            throw new AssertionError("Simulated fatal error");
        }, err -> {
            callbackCount.incrementAndGet();
            captured.set(err);
        });

        assertFalse(gate.isSyncing());
        assertEquals(2, callbackCount.get());
        assertNotNull(captured.get());
    }

    @Test
    public void classifiesOfflineTimeoutAuthPermissionAndProErrorsAccurately() {
        assertEquals(FirebaseSyncManager.SyncErrorReason.OFFLINE,
                FirebaseSyncManager.classifyError(new FirebaseSyncManager.SyncException(
                        FirebaseSyncManager.SyncErrorReason.OFFLINE, "offline")));
        assertEquals(FirebaseSyncManager.SyncErrorReason.TIMEOUT,
                FirebaseSyncManager.classifyError(new TimeoutException("timed out")));
        assertEquals(FirebaseSyncManager.SyncErrorReason.PERMISSION_DENIED,
                FirebaseSyncManager.classifyError(new RuntimeException("Missing or insufficient permissions")));
        assertEquals(FirebaseSyncManager.SyncErrorReason.UNAUTHENTICATED,
                FirebaseSyncManager.classifyError(new RuntimeException("UNAUTHENTICATED token expired")));
        assertEquals(FirebaseSyncManager.SyncErrorReason.PRO_REQUIRED,
                FirebaseSyncManager.classifyError(new FirebaseSyncManager.SyncException(
                        FirebaseSyncManager.SyncErrorReason.PRO_REQUIRED, "pro required")));
        assertEquals(FirebaseSyncManager.SyncErrorReason.UNKNOWN,
                FirebaseSyncManager.classifyError(new RuntimeException("generic failure")));
    }
}
