package com.gymcore.app.data.repository

import com.gymcore.app.data.local.BodyMeasurementEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BodyMeasurementSyncTest {

    @Test
    fun roundTripsBodyMeasurementMapPreservingOptionalNullsAndServerTimestamp() {
        val original = BodyMeasurementEntity().apply {
            uuid = "bm-uuid-1"
            dateEpochMillis = 1_735_000_000_000L
            weightKg = 78.4
            neckCm = 39.1
            waistCm = 82.5
            chestCm = 104.0
            hipCm = null
            armCm = 38.2
            leftArmCm = 38.0
            rightArmCm = 38.4
            leftForearmCm = 29.8
            rightForearmCm = 30.1
            thighCm = null
            leftThighCm = 57.5
            rightThighCm = 58.0
            leftCalfCm = 37.2
            rightCalfCm = 37.6
            bodyFatPercent = 14.8
            navyBodyFatPercent = 15.4
            classicBodyFatPercent = 17.2
            notes = "En ayunas"
            updatedAt = 1_735_000_050_000L
            isDeleted = false
        }

        val doc = BodyMeasurementFirestoreMapper.toMap(original)
        assertEquals("bm-uuid-1", doc[BodyMeasurementFirestoreMapper.FIELD_UUID])
        assertEquals(78.4, doc[BodyMeasurementFirestoreMapper.FIELD_WEIGHT_KG] as Double, 0.0001)
        assertEquals(39.1, doc[BodyMeasurementFirestoreMapper.FIELD_NECK_CM] as Double, 0.0001)
        assertEquals(38.0, doc[BodyMeasurementFirestoreMapper.FIELD_LEFT_ARM_CM] as Double, 0.0001)
        assertEquals(38.4, doc[BodyMeasurementFirestoreMapper.FIELD_RIGHT_ARM_CM] as Double, 0.0001)
        assertEquals(15.4, doc[BodyMeasurementFirestoreMapper.FIELD_NAVY_BODY_FAT_PCT] as Double, 0.0001)
        assertEquals(17.2, doc[BodyMeasurementFirestoreMapper.FIELD_CLASSIC_BODY_FAT_PCT] as Double, 0.0001)
        assertNull(doc[BodyMeasurementFirestoreMapper.FIELD_HIP_CM])

        val restored = BodyMeasurementFirestoreMapper.fromMap(
            "bm-uuid-1", doc, 1_735_000_060_000L
        )
        assertNotNull(restored)
        assertEquals("bm-uuid-1", restored!!.uuid)
        assertEquals(1_735_000_000_000L, restored.dateEpochMillis)
        assertEquals(78.4, restored.weightKg!!, 0.0001)
        assertEquals(39.1, restored.neckCm!!, 0.0001)
        assertEquals(82.5, restored.waistCm!!, 0.0001)
        assertEquals(104.0, restored.chestCm!!, 0.0001)
        assertNull(restored.hipCm)
        assertEquals(38.2, restored.armCm!!, 0.0001)
        assertEquals(38.0, restored.leftArmCm!!, 0.0001)
        assertEquals(38.4, restored.rightArmCm!!, 0.0001)
        assertEquals(29.8, restored.leftForearmCm!!, 0.0001)
        assertEquals(30.1, restored.rightForearmCm!!, 0.0001)
        assertNull(restored.thighCm)
        assertEquals(57.5, restored.leftThighCm!!, 0.0001)
        assertEquals(58.0, restored.rightThighCm!!, 0.0001)
        assertEquals(37.2, restored.leftCalfCm!!, 0.0001)
        assertEquals(37.6, restored.rightCalfCm!!, 0.0001)
        assertEquals(14.8, restored.bodyFatPercent!!, 0.0001)
        assertEquals(15.4, restored.navyBodyFatPercent!!, 0.0001)
        assertEquals(17.2, restored.classicBodyFatPercent!!, 0.0001)
        assertEquals("En ayunas", restored.notes)
        assertEquals(1_735_000_050_000L, restored.updatedAt)
        assertEquals(1_735_000_060_000L, restored.serverUpdatedAt)
        assertTrue(restored.isSynced)
        assertFalse(restored.isDeleted)
    }

    @Test
    fun rejectsInvalidOrEmptyActiveDocumentsButAllowsTombstones() {
        val missingDate: Map<String, Any> = mapOf(
            BodyMeasurementFirestoreMapper.FIELD_WEIGHT_KG to 75.0
        )
        assertNull(BodyMeasurementFirestoreMapper.fromMap("bm-bad-1", missingDate, 100L))

        val noMeasurementsActive: Map<String, Any> = mapOf(
            BodyMeasurementFirestoreMapper.FIELD_DATE_EPOCH to 1_735_000_000_000L,
            BodyMeasurementFirestoreMapper.FIELD_IS_DELETED to false
        )
        assertNull(BodyMeasurementFirestoreMapper.fromMap("bm-bad-2", noMeasurementsActive, 100L))

        val deletedTombstone: Map<String, Any> = mapOf(
            BodyMeasurementFirestoreMapper.FIELD_DATE_EPOCH to 1_735_000_000_000L,
            BodyMeasurementFirestoreMapper.FIELD_IS_DELETED to true,
            BodyMeasurementFirestoreMapper.FIELD_UPDATED_AT to 1_735_000_999_000L
        )
        val tombstone = BodyMeasurementFirestoreMapper.fromMap(
            "bm-del-1", deletedTombstone, 1_735_001_000_000L
        )
        assertNotNull(tombstone)
        assertTrue(tombstone!!.isDeleted)
    }
}
