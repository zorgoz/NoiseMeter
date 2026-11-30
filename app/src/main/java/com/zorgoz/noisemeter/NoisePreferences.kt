package com.zorgoz.noisemeter

import android.content.Context

class NoisePreferences(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    var correctionDb: Float
        get() = preferences.getFloat(KEY_CORRECTION_DB, 0f).takeIf { it.isFinite() }
            ?.coerceIn(-100f, 100f) ?: 0f
        set(value) {
            if (value.isFinite()) {
                preferences.edit().putFloat(KEY_CORRECTION_DB, value.coerceIn(-100f, 100f)).apply()
            }
        }

    var useCustomThresholds: Boolean
        get() = preferences.getBoolean(KEY_USE_CUSTOM_THRESHOLDS, false)
        set(value) = preferences.edit().putBoolean(KEY_USE_CUSTOM_THRESHOLDS, value).apply()

    var keepScreenOn: Boolean
        get() = preferences.getBoolean(KEY_KEEP_SCREEN_ON, false)
        set(value) = preferences.edit().putBoolean(KEY_KEEP_SCREEN_ON, value).apply()

    fun thresholds(): Thresholds {
        val thresholds = Thresholds(
            preferences.getFloat(KEY_MINIMUM_DB, Thresholds.DEFAULT.minimumDb),
            preferences.getFloat(KEY_ORANGE_DB, Thresholds.DEFAULT.orangeDb),
            preferences.getFloat(KEY_RED_DB, Thresholds.DEFAULT.redDb),
            preferences.getFloat(KEY_MAXIMUM_DB, Thresholds.DEFAULT.maximumDb)
        )
        return thresholds.takeIf { it.isValid } ?: Thresholds.DEFAULT
    }

    fun saveThresholds(thresholds: Thresholds): Boolean {
        if (!thresholds.isValid) return false
        preferences.edit()
            .putFloat(KEY_MINIMUM_DB, thresholds.minimumDb)
            .putFloat(KEY_ORANGE_DB, thresholds.orangeDb)
            .putFloat(KEY_RED_DB, thresholds.redDb)
            .putFloat(KEY_MAXIMUM_DB, thresholds.maximumDb)
            .apply()
        return true
    }

    private companion object {
        const val PREFERENCES_NAME = "noise_meter_settings"
        const val KEY_CORRECTION_DB = "calibration_correction_db"
        const val KEY_USE_CUSTOM_THRESHOLDS = "use_custom_thresholds"
        const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        const val KEY_MINIMUM_DB = "gauge_minimum_db"
        const val KEY_ORANGE_DB = "orange_boundary_db"
        const val KEY_RED_DB = "red_boundary_db"
        const val KEY_MAXIMUM_DB = "gauge_maximum_db"
    }
}
