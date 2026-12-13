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
        original.waistCm = 82.5;
        original.chestCm = 104.0;
        original.hipCm = null;
        original.armCm = 38.2;
        original.thighCm = null;
        original.bodyFatPercent = 14.8;
        original.notes = "En ayunas";
        original.updatedAt = 1_735_000_050_000L;
        original.isDeleted = false;

        Map<String, Object> doc = BodyMeasurementFirestoreMapper.toMap(original);
        assertEquals("bm-uuid-1", doc.get(BodyMeasurementFirestoreMapper.FIELD_UUID));
        assertEquals(78.4, (Double) doc.get(BodyMeasurementFirestoreMapper.FIELD_WEIGHT_KG), 0.0001);
        assertNull(doc.get(BodyMeasurementFirestoreMapper.FIELD_HIP_CM));

        BodyMeasurementEntity restored = BodyMeasurementFirestoreMapper.fromMap(
                "bm-uuid-1", doc, 1_735_000_060_000L);
        assertNotNull(restored);
        assertEquals("bm-uuid-1", restored.uuid);
        assertEquals(1_735_000_000_000L, restored.dateEpochMillis);
        assertEquals(78.4, restored.weightKg, 0.0001);
        assertEquals(82.5, restored.waistCm, 0.0001);
        assertEquals(104.0, restored.chestCm, 0.0001);
        assertNull(restored.hipCm);
        assertEquals(38.2, restored.armCm, 0.0001);
        assertNull(restored.thighCm);
        assertEquals(14.8, restored.bodyFatPercent, 0.0001);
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
