package com.gymcore.app.data.repository;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.gymcore.app.data.local.MealGroupEntity;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

public class MealGroupSyncTest {

    @Test
    public void serializesAndDeserializesMealGroupEntityForFirestore() {
        MealGroupEntity original = new MealGroupEntity();
        original.id = 42L;
        original.uuid = "pre-workout-uuid-01";
        original.name = "Pre-entreno";
        original.sortOrder = 4;
        original.updatedAt = 1_765_000_123_456L;
        original.isDeleted = false;
        original.isSynced = false;

        Map<String, Object> firestoreDoc = MealGroupFirestoreMapper.toMap(original);
        assertEquals("pre-workout-uuid-01", firestoreDoc.get(MealGroupFirestoreMapper.FIELD_UUID));
        assertEquals("Pre-entreno", firestoreDoc.get(MealGroupFirestoreMapper.FIELD_NAME));
        assertEquals(4, firestoreDoc.get(MealGroupFirestoreMapper.FIELD_SORT_ORDER));
        assertEquals(1_765_000_123_456L, firestoreDoc.get(MealGroupFirestoreMapper.FIELD_UPDATED_AT));
        assertEquals(Boolean.FALSE, firestoreDoc.get(MealGroupFirestoreMapper.FIELD_IS_DELETED));

        // Firestore returns integer numbers as Long on Android
        Map<String, Object> remoteSnapshotData = new HashMap<>(firestoreDoc);
        remoteSnapshotData.put(MealGroupFirestoreMapper.FIELD_SORT_ORDER, 4L);
        remoteSnapshotData.put(MealGroupFirestoreMapper.FIELD_IS_DELETED, Boolean.TRUE);

        MealGroupEntity restored = MealGroupFirestoreMapper.fromMap("pre-workout-uuid-01", remoteSnapshotData);
        assertNotNull(restored);
        assertEquals(0L, restored.id);
        assertEquals("pre-workout-uuid-01", restored.uuid);
        assertEquals("Pre-entreno", restored.name);
        assertEquals(4, restored.sortOrder);
        assertEquals(1_765_000_123_456L, restored.updatedAt);
        assertTrue(restored.isDeleted);
        assertTrue("Deserialized Firestore meal group must be marked isSynced=true", restored.isSynced);
    }

    @Test
    public void rejectsInvalidOrIncompleteFirestoreMealGroupDocuments() {
        Map<String, Object> validData = new HashMap<>();
        validData.put(MealGroupFirestoreMapper.FIELD_NAME, "Colación");
        assertNull(MealGroupFirestoreMapper.fromMap(null, validData));
        assertNull(MealGroupFirestoreMapper.fromMap("   ", validData));
        assertNull(MealGroupFirestoreMapper.fromMap("group-1", null));

        Map<String, Object> blankNameData = new HashMap<>();
        blankNameData.put(MealGroupFirestoreMapper.FIELD_NAME, "   ");
        assertNull(MealGroupFirestoreMapper.fromMap("group-1", blankNameData));

        Map<String, Object> minimalData = new HashMap<>();
        minimalData.put(MealGroupFirestoreMapper.FIELD_NAME, "Post-entreno");
        MealGroupEntity minimal = MealGroupFirestoreMapper.fromMap("group-2", minimalData);
        assertNotNull(minimal);
        assertEquals("Post-entreno", minimal.name);
        assertEquals(0, minimal.sortOrder);
        assertEquals(0L, minimal.updatedAt);
        assertFalse(minimal.isDeleted);
        assertTrue(minimal.isSynced);
    }

    @Test
    public void computesMonotonicServerTimestampCursorWithoutUsingLocalClock() {
        assertEquals(0L, FirebaseSyncManager.computeNextServerCursor(0L, 0L));
        assertEquals(1_700_000_500L, FirebaseSyncManager.computeNextServerCursor(0L, 1_700_000_500L));
        assertEquals(1_700_000_500L, FirebaseSyncManager.computeNextServerCursor(1_700_000_500L, 0L));
        assertEquals(1_700_000_500L,
                FirebaseSyncManager.computeNextServerCursor(1_700_000_500L, 1_699_000_000L));
        assertEquals(1_700_009_999L,
                FirebaseSyncManager.computeNextServerCursor(1_700_000_500L, 1_700_009_999L));
    }
}
