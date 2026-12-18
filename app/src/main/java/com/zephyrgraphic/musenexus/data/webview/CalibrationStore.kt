package com.zephyrgraphic.musenexus.data.webview

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Persistent store for live-calibrated Muse.ai selectors & cookie markers (v2.0). */
@Singleton
class CalibrationStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("muse_nexus_calibration", Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(
        CalibrationConfig.fromJson(prefs.getString(KEY_CONFIG_JSON, null))
    )
    val config: StateFlow<CalibrationConfig> = _config.asStateFlow()

    val current: CalibrationConfig get() = _config.value

    fun save(newConfig: CalibrationConfig) {
        val normalized = newConfig.normalized()
        prefs.edit().putString(KEY_CONFIG_JSON, normalized.toJson()).apply()
        _config.value = normalized
    }

    fun resetToDefault() {
        val defaults = CalibrationConfig()
        prefs.edit().remove(KEY_CONFIG_JSON).apply()
        _config.value = defaults
    }

    private companion object {
        const val KEY_CONFIG_JSON = "calibration_config_json"
    }
}
