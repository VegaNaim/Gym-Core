package com.gymcore.app.billing

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntitlementsManagerTest {

    @Test
    fun freePlanKeepsDailyFeaturesAndShortTermAnalyticsUnlimited() {
        assertTrue(hasAccess(EntitlementsManager.Feature.ROUTINE_CREATION))
        assertTrue(hasAccess(EntitlementsManager.Feature.WORKOUT_LOGGING))
        assertTrue(hasAccess(EntitlementsManager.Feature.REST_TIMER))
        assertTrue(hasAccess(EntitlementsManager.Feature.PLATE_CALCULATOR))
        assertTrue(hasAccess(EntitlementsManager.Feature.NUTRITION_LOGGING))
        assertTrue(hasAccess(EntitlementsManager.Feature.DAY_ANALYTICS))
        assertTrue(hasAccess(EntitlementsManager.Feature.WEEK_ANALYTICS))
    }

    @Test
    fun onlyProUnlocksLongTermAnalyticsAndContinuousCloudSync() {
        assertFalse(hasAccess(EntitlementsManager.Feature.MONTH_ANALYTICS))
        assertFalse(hasAccess(EntitlementsManager.Feature.YEAR_ANALYTICS))
        assertFalse(hasAccess(EntitlementsManager.Feature.CONTINUOUS_CLOUD_SYNC))
        assertTrue(
            EntitlementsManager.hasAccess(
                EntitlementsManager.Feature.MONTH_ANALYTICS, true, true
            )
        )
        assertTrue(
            EntitlementsManager.hasAccess(
                EntitlementsManager.Feature.YEAR_ANALYTICS, true, true
            )
        )
        assertTrue(
            EntitlementsManager.hasAccess(
                EntitlementsManager.Feature.CONTINUOUS_CLOUD_SYNC, true, true
            )
        )
    }

    @Test
    fun freePlanCanBackUpOnceButNotContinueSyncingAfterward() {
        assertTrue(
            EntitlementsManager.hasAccess(
                EntitlementsManager.Feature.INITIAL_CLOUD_BACKUP, false, false
            )
        )
        assertFalse(
            EntitlementsManager.hasAccess(
                EntitlementsManager.Feature.INITIAL_CLOUD_BACKUP, false, true
            )
        )
        assertTrue(
            EntitlementsManager.hasAccess(
                EntitlementsManager.Feature.INITIAL_CLOUD_BACKUP, true, true
            )
        )
    }

    @Test
    fun remoteProOverrideActivePermanentAndFutureExpiry() {
        val now = 1_700_000_000_000L
        assertTrue(EntitlementsManager.isRemoteOverrideActive(true, 0L, now))
        assertTrue(EntitlementsManager.isRemoteOverrideActive(true, now + 60_000L, now))
        assertTrue(EntitlementsManager.resolveIsPro(false, true, 0L, now))
        assertTrue(EntitlementsManager.resolveIsPro(false, true, now + 60_000L, now))
    }

    @Test
    fun remoteProOverrideExpiredDoesNotGrantPro() {
        val now = 1_700_000_000_000L
        assertFalse(EntitlementsManager.isRemoteOverrideActive(true, now - 1L, now))
        assertFalse(EntitlementsManager.isRemoteOverrideActive(true, now, now))
        assertFalse(EntitlementsManager.resolveIsPro(false, true, now - 10_000L, now))
        // Play Billing subscription still grants Pro even when remote override is expired
        assertTrue(EntitlementsManager.resolveIsPro(true, true, now - 10_000L, now))
    }

    @Test
    fun remoteProOverrideDisabledDoesNotGrantProOrTouchPlayBilling() {
        val now = 1_700_000_000_000L
        val prefs = InMemorySharedPreferences()

        EntitlementsManager.saveRemoteProOverride(prefs, true, "Founder Pro", now + 86_400_000L)
        assertTrue(EntitlementsManager.readRemoteProEntitlement(prefs).isActive(now))
        assertEquals("Founder Pro", EntitlementsManager.readRemoteProEntitlement(prefs).planLabel)

        EntitlementsManager.saveRemoteProOverride(prefs, false, null, 0L)
        val disabled = EntitlementsManager.readRemoteProEntitlement(prefs)
        assertFalse(disabled.enabled)
        assertFalse(disabled.isActive(now))
        assertNull(disabled.planLabel)
        assertTrue(EntitlementsManager.resolveIsPro(true, disabled.enabled, disabled.expiresAtMillis, now))
    }

    @Test
    fun clearRemoteProOverrideOnSignOutRemovesOnlyOverrideKeys() {
        val now = 1_700_000_000_000L
        val prefs = InMemorySharedPreferences()
        prefs.edit().putBoolean("unrelated_play_billing_key", true).apply()

        EntitlementsManager.saveRemoteProOverride(prefs, true, "Beta Tester", 0L)
        assertTrue(EntitlementsManager.readRemoteProEntitlement(prefs).isActive(now))

        EntitlementsManager.clearRemoteProOverride(prefs)
        val cleared = EntitlementsManager.readRemoteProEntitlement(prefs)
        assertFalse(cleared.enabled)
        assertFalse(cleared.isActive(now))
        assertNull(cleared.planLabel)
        assertEquals(0L, cleared.expiresAtMillis)
        assertTrue(prefs.getBoolean("unrelated_play_billing_key", false))
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = HashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = HashMap(data)
        override fun getString(key: String, defValue: String?): String? = data[key] as? String ?: defValue
        override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = EditorImpl()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        private inner class EditorImpl : SharedPreferences.Editor {
            private val pending = HashMap<String, Any?>()
            private val removals = HashSet<String>()
            private var clearAll = false

            override fun putString(key: String, value: String?): SharedPreferences.Editor { pending[key] = value; return this }
            override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor = this
            override fun putInt(key: String, value: Int): SharedPreferences.Editor { pending[key] = value; return this }
            override fun putLong(key: String, value: Long): SharedPreferences.Editor { pending[key] = value; return this }
            override fun putFloat(key: String, value: Float): SharedPreferences.Editor { pending[key] = value; return this }
            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor { pending[key] = value; return this }
            override fun remove(key: String): SharedPreferences.Editor { removals.add(key); return this }
            override fun clear(): SharedPreferences.Editor { clearAll = true; return this }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (clearAll) data.clear()
                for (k in removals) data.remove(k)
                for ((k, v) in pending) {
                    if (v == null) data.remove(k) else data[k] = v
                }
            }
        }
    }

    companion object {
        private fun hasAccess(feature: EntitlementsManager.Feature): Boolean {
            return EntitlementsManager.hasAccess(feature, false, false)
        }
    }
}
