package com.gymcore.app.billing

import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData

object EntitlementsManager {
    private const val PREFS_NAME = "gymcore_entitlements"
    private const val KEY_REMOTE_PRO_OVERRIDE = "remote_pro_override"
    private const val KEY_REMOTE_PRO_PLAN_LABEL = "remote_pro_plan_label"
    private const val KEY_REMOTE_PRO_EXPIRES_AT = "remote_pro_expires_at"

    private val _remoteProState = MutableLiveData(RemoteProEntitlement())

    enum class Feature {
        ROUTINE_CREATION,
        WORKOUT_LOGGING,
        REST_TIMER,
        PLATE_CALCULATOR,
        NUTRITION_LOGGING,
        DAY_ANALYTICS,
        WEEK_ANALYTICS,
        MONTH_ANALYTICS,
        YEAR_ANALYTICS,
        INITIAL_CLOUD_BACKUP,
        CONTINUOUS_CLOUD_SYNC
    }

    data class RemoteProEntitlement(
        val enabled: Boolean = false,
        val planLabel: String? = null,
        val expiresAtMillis: Long = 0L
    ) {
        fun isActive(nowMillis: Long = System.currentTimeMillis()): Boolean =
            isRemoteOverrideActive(enabled, expiresAtMillis, nowMillis)
    }

    @JvmStatic
    val remoteProState: LiveData<RemoteProEntitlement>
        get() = _remoteProState

    @JvmStatic
    fun hasAccess(
        feature: Feature,
        isPro: Boolean,
        hasCompletedInitialBackup: Boolean
    ): Boolean = when (feature) {
        Feature.ROUTINE_CREATION,
        Feature.WORKOUT_LOGGING,
        Feature.REST_TIMER,
        Feature.PLATE_CALCULATOR,
        Feature.NUTRITION_LOGGING,
        Feature.DAY_ANALYTICS,
        Feature.WEEK_ANALYTICS -> true

        Feature.MONTH_ANALYTICS,
        Feature.YEAR_ANALYTICS,
        Feature.CONTINUOUS_CLOUD_SYNC -> isPro

        Feature.INITIAL_CLOUD_BACKUP -> isPro || !hasCompletedInitialBackup
    }

    @JvmStatic
    @JvmOverloads
    fun isRemoteOverrideActive(
        enabled: Boolean,
        expiresAtMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean = enabled && (expiresAtMillis <= 0L || expiresAtMillis > nowMillis)

    @JvmStatic
    @JvmOverloads
    fun resolveIsPro(
        hasPlaySubscription: Boolean,
        remoteEnabled: Boolean,
        remoteExpiresAtMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean = hasPlaySubscription || isRemoteOverrideActive(remoteEnabled, remoteExpiresAtMillis, nowMillis)

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @JvmStatic
    internal fun readRemoteProEntitlement(sp: SharedPreferences): RemoteProEntitlement =
        RemoteProEntitlement(
            enabled = sp.getBoolean(KEY_REMOTE_PRO_OVERRIDE, false),
            planLabel = sp.getString(KEY_REMOTE_PRO_PLAN_LABEL, null)?.takeIf { it.isNotBlank() },
            expiresAtMillis = sp.getLong(KEY_REMOTE_PRO_EXPIRES_AT, 0L)
        )

    @JvmStatic
    internal fun saveRemoteProOverride(
        sp: SharedPreferences,
        enabled: Boolean,
        planLabel: String?,
        expiresAtMillis: Long
    ): RemoteProEntitlement {
        val cleanLabel = if (enabled) planLabel?.trim()?.takeIf { it.isNotBlank() } else null
        val cleanExpiry = if (enabled) expiresAtMillis.coerceAtLeast(0L) else 0L
        sp.edit()
            .putBoolean(KEY_REMOTE_PRO_OVERRIDE, enabled)
            .putString(KEY_REMOTE_PRO_PLAN_LABEL, cleanLabel)
            .putLong(KEY_REMOTE_PRO_EXPIRES_AT, cleanExpiry)
            .apply()
        return RemoteProEntitlement(
            enabled = enabled,
            planLabel = cleanLabel,
            expiresAtMillis = cleanExpiry
        )
    }

    @JvmStatic
    internal fun clearRemoteProOverride(sp: SharedPreferences) {
        sp.edit()
            .remove(KEY_REMOTE_PRO_OVERRIDE)
            .remove(KEY_REMOTE_PRO_PLAN_LABEL)
            .remove(KEY_REMOTE_PRO_EXPIRES_AT)
            .apply()
    }

    @JvmStatic
    fun getRemoteProEntitlement(context: Context): RemoteProEntitlement =
        readRemoteProEntitlement(prefs(context))

    @JvmStatic
    fun setRemoteProOverride(
        context: Context,
        enabled: Boolean,
        planLabel: String?,
        expiresAtMillis: Long
    ) {
        val updated = saveRemoteProOverride(prefs(context), enabled, planLabel, expiresAtMillis)
        _remoteProState.postValue(updated)
    }

    @JvmStatic
    fun clearRemoteProOverride(context: Context) {
        clearRemoteProOverride(prefs(context))
        _remoteProState.postValue(RemoteProEntitlement())
    }

    @JvmStatic
    @JvmOverloads
    fun isRemoteProActive(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean = getRemoteProEntitlement(context).isActive(nowMillis)

    @JvmStatic
    @JvmOverloads
    fun isEffectivePro(
        context: Context,
        playBillingIsPro: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val remote = getRemoteProEntitlement(context)
        return resolveIsPro(playBillingIsPro, remote.enabled, remote.expiresAtMillis, nowMillis)
    }

    @JvmStatic
    @JvmOverloads
    fun getActiveRemotePlanLabel(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ): String? {
        val remote = getRemoteProEntitlement(context)
        return if (remote.isActive(nowMillis)) remote.planLabel else null
    }
}
