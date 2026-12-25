package com.gymcore.app.data.repository

import com.gymcore.app.data.local.MealGroupEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MealGroupSyncTest {

    @Test
    fun serializesAndDeserializesMealGroupEntityForFirestore() {
        val original = MealGroupEntity().apply {
            id = 42L
            uuid = "pre-workout-uuid-01"
            name = "Pre-entreno"
            sortOrder = 4
            updatedAt = 1_765_000_123_456L
            isDeleted = false
            isSynced = false
        }

        val firestoreDoc = MealGroupFirestoreMapper.toMap(original)
        assertEquals("pre-workout-uuid-01", firestoreDoc[MealGroupFirestoreMapper.FIELD_UUID])
        assertEquals("Pre-entreno", firestoreDoc[MealGroupFirestoreMapper.FIELD_NAME])
        assertEquals(4, firestoreDoc[MealGroupFirestoreMapper.FIELD_SORT_ORDER])
        assertEquals(1_765_000_123_456L, firestoreDoc[MealGroupFirestoreMapper.FIELD_UPDATED_AT])
        assertEquals(false, firestoreDoc[MealGroupFirestoreMapper.FIELD_IS_DELETED])

        // Firestore returns integer numbers as Long on Android
        val remoteSnapshotData = HashMap(firestoreDoc).apply {
            this[MealGroupFirestoreMapper.FIELD_SORT_ORDER] = 4L
            this[MealGroupFirestoreMapper.FIELD_IS_DELETED] = true
        }

        val restored = MealGroupFirestoreMapper.fromMap("pre-workout-uuid-01", remoteSnapshotData)
        assertNotNull(restored)
        assertEquals(0L, restored!!.id)
        assertEquals("pre-workout-uuid-01", restored.uuid)
        assertEquals("Pre-entreno", restored.name)
        assertEquals(4, restored.sortOrder)
        assertEquals(1_765_000_123_456L, restored.updatedAt)
        assertTrue(restored.isDeleted)
        assertTrue("Deserialized Firestore meal group must be marked isSynced=true", restored.isSynced)
    }

    @Test
    fun rejectsInvalidOrIncompleteFirestoreMealGroupDocuments() {
        val validData: Map<String, Any> = mapOf(MealGroupFirestoreMapper.FIELD_NAME to "Colación")
        assertNull(MealGroupFirestoreMapper.fromMap(null, validData))
        assertNull(MealGroupFirestoreMapper.fromMap("   ", validData))
        assertNull(MealGroupFirestoreMapper.fromMap("group-1", null))

        val blankNameData: Map<String, Any> = mapOf(MealGroupFirestoreMapper.FIELD_NAME to "   ")
        assertNull(MealGroupFirestoreMapper.fromMap("group-1", blankNameData))

        val minimalData: Map<String, Any> = mapOf(MealGroupFirestoreMapper.FIELD_NAME to "Post-entreno")
        val minimal = MealGroupFirestoreMapper.fromMap("group-2", minimalData)
        assertNotNull(minimal)
        assertEquals("Post-entreno", minimal!!.name)
        assertEquals(0, minimal.sortOrder)
        assertEquals(0L, minimal.updatedAt)
        assertFalse(minimal.isDeleted)
        assertTrue(minimal.isSynced)
    }

    @Test
    fun computesMonotonicServerTimestampCursorWithoutUsingLocalClock() {
        assertEquals(0L, FirebaseSyncManager.computeNextServerCursor(0L, 0L))
        assertEquals(1_700_000_500L, FirebaseSyncManager.computeNextServerCursor(0L, 1_700_000_500L))
        assertEquals(1_700_000_500L, FirebaseSyncManager.computeNextServerCursor(1_700_000_500L, 0L))
        assertEquals(
            1_700_000_500L,
            FirebaseSyncManager.computeNextServerCursor(1_700_000_500L, 1_699_000_000L)
        )
        assertEquals(
            1_700_009_999L,
            FirebaseSyncManager.computeNextServerCursor(1_700_000_500L, 1_700_009_999L)
        )
    }
}
