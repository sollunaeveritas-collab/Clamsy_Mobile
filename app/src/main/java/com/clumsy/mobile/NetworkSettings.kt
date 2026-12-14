package com.clumsy.mobile

import android.content.Context
import android.content.SharedPreferences

data class NetworkSettings(
    val lagMs: Int = 100,
    val jitterMs: Int = 20,
    val packetLossPercent: Int = 5,
    val duplicatePercent: Int = 0,
    val reorderPercent: Int = 0,
    val throttleKbps: Int = 0,
    val selectedOnly: Boolean = false,
    val selectedApps: Set<String> = emptySet()
) {
    fun normalized() = copy(
        lagMs = lagMs.coerceIn(0, 2_000),
        jitterMs = jitterMs.coerceIn(0, 1_000),
        packetLossPercent = packetLossPercent.coerceIn(0, 100),
        duplicatePercent = duplicatePercent.coerceIn(0, 100),
        reorderPercent = reorderPercent.coerceIn(0, 100),
        throttleKbps = throttleKbps.coerceIn(0, 100_000)
    )
}

object SettingsStore {
    private const val PREFS = "clumsy_mobile_settings"
    private const val KEY_LAG = "lag_ms"
    private const val KEY_JITTER = "jitter_ms"
    private const val KEY_LOSS = "loss_percent"
    private const val KEY_DUPLICATE = "duplicate_percent"
    private const val KEY_REORDER = "reorder_percent"
    private const val KEY_THROTTLE = "throttle_kbps"
    private const val KEY_SELECTED_ONLY = "selected_only"
    private const val KEY_SELECTED_APPS = "selected_apps"

    @Volatile private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) synchronized(this) {
            if (prefs == null) prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
    }

    fun load(): NetworkSettings {
        val p = checkNotNull(prefs) { "SettingsStore.init(context) must be called first" }
        return NetworkSettings(
            lagMs = p.getInt(KEY_LAG, 100),
            jitterMs = p.getInt(KEY_JITTER, 20),
            packetLossPercent = p.getInt(KEY_LOSS, 5),
            duplicatePercent = p.getInt(KEY_DUPLICATE, 0),
            reorderPercent = p.getInt(KEY_REORDER, 0),
            throttleKbps = p.getInt(KEY_THROTTLE, 0),
            selectedOnly = p.getBoolean(KEY_SELECTED_ONLY, false),
            selectedApps = p.getStringSet(KEY_SELECTED_APPS, emptySet())?.toSet() ?: emptySet()
        ).normalized()
    }

    fun update(transform: (NetworkSettings) -> NetworkSettings) {
        val p = checkNotNull(prefs) { "SettingsStore.init(context) must be called first" }
        val value = transform(load()).normalized()
        p.edit()
            .putInt(KEY_LAG, value.lagMs)
            .putInt(KEY_JITTER, value.jitterMs)
            .putInt(KEY_LOSS, value.packetLossPercent)
            .putInt(KEY_DUPLICATE, value.duplicatePercent)
            .putInt(KEY_REORDER, value.reorderPercent)
            .putInt(KEY_THROTTLE, value.throttleKbps)
            .putBoolean(KEY_SELECTED_ONLY, value.selectedOnly)
            .putStringSet(KEY_SELECTED_APPS, value.selectedApps.toSet())
            .apply()
    }
}
