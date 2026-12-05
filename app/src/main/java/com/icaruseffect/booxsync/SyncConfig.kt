package com.icaruseffect.booxsync

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings

/**
 * SharedPreferences-backed configuration and run-status store.
 *
 * Holds per-target connection settings (CWA + KOReader sync), global device
 * name / auto-sync flag, and the status of the most recent sync run so the UI
 * can render it without a database.
 */
class SyncConfig private constructor(
    private val prefs: SharedPreferences,
    private val context: Context
) {

    companion object {
        const val TARGET_CWA = "cwa"
        const val TARGET_KOSYNC = "kosync"
        const val TARGET_BOOKORBIT = "bookorbit"

        fun get(context: Context): SyncConfig = SyncConfig(
            context.getSharedPreferences("booxsync_config", Context.MODE_PRIVATE),
            context.applicationContext
        )
    }

    // --- per-target connection settings ---

    fun targetEnabled(target: String): Boolean = prefs.getBoolean("enabled_$target", false)
    fun setTargetEnabled(target: String, enabled: Boolean) =
        prefs.edit().putBoolean("enabled_$target", enabled).apply()

    fun baseUrl(target: String): String = prefs.getString("base_$target", "").orEmpty()
    fun setBaseUrl(target: String, url: String) = prefs.edit().putString("base_$target", url).apply()

    fun username(target: String): String = prefs.getString("user_$target", "").orEmpty()
    fun setUsername(target: String, user: String) = prefs.edit().putString("user_$target", user).apply()

    fun password(target: String): String = prefs.getString("pass_$target", "").orEmpty()
    fun setPassword(target: String, pass: String) = prefs.edit().putString("pass_$target", pass).apply()

    fun insecureTls(target: String): Boolean = prefs.getBoolean("insecure_$target", false)
    fun setInsecureTls(target: String, value: Boolean) =
        prefs.edit().putBoolean("insecure_$target", value).apply()

    // --- global ---

    /**
     * Human-readable device label pushed as the sync `device` field. Defaults to
     * the system device name; the user can override it in the UI.
     */
    var deviceName: String
        get() = prefs.getString("device_name", null)?.takeIf { it.isNotBlank() } ?: systemDeviceName()
        set(value) = prefs.edit().putString("device_name", value).apply()

    var autoSyncEnabled: Boolean
        get() = prefs.getBoolean("auto_sync", false)
        set(value) = prefs.edit().putBoolean("auto_sync", value).apply()

    /** Opt-in two-way sync: pull remote kosync progress back into NeoReader. */
    var twoWayEnabled: Boolean
        get() = prefs.getBoolean("two_way_sync", false)
        set(value) = prefs.edit().putBoolean("two_way_sync", value).apply()

    /**
     * Best available system device name: the user-facing Android device name,
     * else the build model, else the build device codename.
     */
    private fun systemDeviceName(): String {
        Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        return Build.MODEL?.takeIf { it.isNotBlank() }
            ?: Build.DEVICE?.takeIf { it.isNotBlank() }
            ?: "android-device"
    }

    // --- last-run status ---

    var lastRunTimestamp: Long
        get() = prefs.getLong("last_run_ts", 0L)
        set(value) = prefs.edit().putLong("last_run_ts", value).apply()

    var lastRunSummary: String
        get() = prefs.getString("last_run_summary", "").orEmpty()
        set(value) = prefs.edit().putString("last_run_summary", value).apply()

    fun targetPushedCount(target: String): Int = prefs.getInt("pushed_$target", 0)
    fun setTargetPushedCount(target: String, count: Int) =
        prefs.edit().putInt("pushed_$target", count).apply()

    fun targetLastError(target: String): String = prefs.getString("error_$target", "").orEmpty()
    fun setTargetLastError(target: String, error: String) =
        prefs.edit().putString("error_$target", error).apply()

    fun targetLastSuccess(target: String): Long = prefs.getLong("success_$target", 0L)
    fun setTargetLastSuccess(target: String, ts: Long) =
        prefs.edit().putLong("success_$target", ts).apply()
}
