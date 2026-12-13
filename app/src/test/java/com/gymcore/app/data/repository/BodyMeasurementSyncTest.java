package com.gymcore.app.data.repository;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.gymcore.app.data.local.BodyMeasurementEntity;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

public class BodyMeasurementSyncTest {

    @Test
    public void roundTripsBodyMeasurementMapPreservingOptionalNullsAndServerTimestamp() {
        BodyMeasurementEntity original = new BodyMeasurementEntity();
        original.uuid = "bm-uuid-1";
        original.dateEpochMillis = 1_735_000_000_000L;
        original.weightKg = 78.4;
        original.neckCm = 39.1;
        original.waistCm = 82.5;
        original.chestCm = 104.0;
        original.hipCm = null;
        original.armCm = 38.2;
        original.leftArmCm = 38.0;
        original.rightArmCm = 38.4;
        original.leftForearmCm = 29.8;
        original.rightForearmCm = 30.1;
        original.thighCm = null;
        original.leftThighCm = 57.5;
        original.rightThighCm = 58.0;
        original.leftCalfCm = 37.2;
        original.rightCalfCm = 37.6;
        original.bodyFatPercent = 14.8;
        original.navyBodyFatPercent = 15.4;
        original.classicBodyFatPercent = 17.2;
        original.notes = "En ayunas";
        original.updatedAt = 1_735_000_050_000L;
        original.isDeleted = false;

        Map<String, Object> doc = BodyMeasurementFirestoreMapper.toMap(original);
        assertEquals("bm-uuid-1", doc.get(BodyMeasurementFirestoreMapper.FIELD_UUID));
        assertEquals(78.4, (Double) doc.get(BodyMeasurementFirestoreMapper.FIELD_WEIGHT_KG), 0.0001);
        assertEquals(39.1, (Double) doc.get(BodyMeasurementFirestoreMapper.FIELD_NECK_CM), 0.0001);
        assertEquals(38.0, (Double) doc.get(BodyMeasurementFirestoreMapper.FIELD_LEFT_ARM_CM), 0.0001);
        assertEquals(38.4, (Double) doc.get(BodyMeasurementFirestoreMapper.FIELD_RIGHT_ARM_CM), 0.0001);
        assertEquals(15.4, (Double) doc.get(BodyMeasurementFirestoreMapper.FIELD_NAVY_BODY_FAT_PCT), 0.0001);
        assertEquals(17.2, (Double) doc.get(BodyMeasurementFirestoreMapper.FIELD_CLASSIC_BODY_FAT_PCT), 0.0001);
        assertNull(doc.get(BodyMeasurementFirestoreMapper.FIELD_HIP_CM));

        BodyMeasurementEntity restored = BodyMeasurementFirestoreMapper.fromMap(
                "bm-uuid-1", doc, 1_735_000_060_000L);
        assertNotNull(restored);
        assertEquals("bm-uuid-1", restored.uuid);
        assertEquals(1_735_000_000_000L, restored.dateEpochMillis);
        assertEquals(78.4, restored.weightKg, 0.0001);
        assertEquals(39.1, restored.neckCm, 0.0001);
        assertEquals(82.5, restored.waistCm, 0.0001);
        assertEquals(104.0, restored.chestCm, 0.0001);
        assertNull(restored.hipCm);
        assertEquals(38.2, restored.armCm, 0.0001);
        assertEquals(38.0, restored.leftArmCm, 0.0001);
        assertEquals(38.4, restored.rightArmCm, 0.0001);
        assertEquals(29.8, restored.leftForearmCm, 0.0001);
        assertEquals(30.1, restored.rightForearmCm, 0.0001);
        assertNull(restored.thighCm);
        assertEquals(57.5, restored.leftThighCm, 0.0001);
        assertEquals(58.0, restored.rightThighCm, 0.0001);
        assertEquals(37.2, restored.leftCalfCm, 0.0001);
        assertEquals(37.6, restored.rightCalfCm, 0.0001);
        assertEquals(14.8, restored.bodyFatPercent, 0.0001);
        assertEquals(15.4, restored.navyBodyFatPercent, 0.0001);
        assertEquals(17.2, restored.classicBodyFatPercent, 0.0001);
        assertEquals("En ayunas", restored.notes);
        assertEquals(1_735_000_050_000L, restored.updatedAt);
        assertEquals(1_735_000_060_000L, restored.serverUpdatedAt);
        assertTrue(restored.isSynced);
        assertFalse(restored.isDeleted);
    }

    @Test
    public void rejectsInvalidOrEmptyActiveDocumentsButAllowsTombstones() {
        Map<String, Object> missingDate = new HashMap<>();
        missingDate.put(BodyMeasurementFirestoreMapper.FIELD_WEIGHT_KG, 75.0);
        assertNull(BodyMeasurementFirestoreMapper.fromMap("bm-bad-1", missingDate, 100L));

        Map<String, Object> noMeasurementsActive = new HashMap<>();
        noMeasurementsActive.put(BodyMeasurementFirestoreMapper.FIELD_DATE_EPOCH, 1_735_000_000_000L);
        noMeasurementsActive.put(BodyMeasurementFirestoreMapper.FIELD_IS_DELETED, false);
        assertNull(BodyMeasurementFirestoreMapper.fromMap("bm-bad-2", noMeasurementsActive, 100L));

        Map<String, Object> deletedTombstone = new HashMap<>();
        deletedTombstone.put(BodyMeasurementFirestoreMapper.FIELD_DATE_EPOCH, 1_735_000_000_000L);
        deletedTombstone.put(BodyMeasurementFirestoreMapper.FIELD_IS_DELETED, true);
        deletedTombstone.put(BodyMeasurementFirestoreMapper.FIELD_UPDATED_AT, 1_735_000_999_000L);
        BodyMeasurementEntity tombstone = BodyMeasurementFirestoreMapper.fromMap(
                "bm-del-1", deletedTombstone, 1_735_001_000_000L);
        assertNotNull(tombstone);
        assertTrue(tombstone.isDeleted);
    }
}
