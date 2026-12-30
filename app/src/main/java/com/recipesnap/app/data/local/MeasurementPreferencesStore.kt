package com.recipesnap.app.data.local

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MeasurementSystem {
    METRIC,
    IMPERIAL
}

enum class BoxSize(
    val label: String,
    val libraryColumns: Int
) {
    SMALL("Small", 3),
    MEDIUM("Medium", 2),
    LARGE("Large", 1)
}

class MeasurementPreferencesStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _unitSystem = MutableStateFlow(readSystem())
    val unitSystem: StateFlow<MeasurementSystem> = _unitSystem.asStateFlow()

    private val _boxSize = MutableStateFlow(readBoxSize())
    val boxSize: StateFlow<BoxSize> = _boxSize.asStateFlow()

    private fun readSystem(): MeasurementSystem {
        val raw = prefs.getString(KEY_UNIT_SYSTEM, MeasurementSystem.METRIC.name)
        return runCatching {
            MeasurementSystem.valueOf(raw ?: MeasurementSystem.METRIC.name)
        }.getOrDefault(MeasurementSystem.METRIC)
    }

    private fun readBoxSize(): BoxSize {
        val raw = prefs.getString(KEY_BOX_SIZE, BoxSize.MEDIUM.name)
        return runCatching {
            BoxSize.valueOf(raw ?: BoxSize.MEDIUM.name)
        }.getOrDefault(BoxSize.MEDIUM)
    }

    fun setUnitSystem(system: MeasurementSystem) {
        prefs.edit().putString(KEY_UNIT_SYSTEM, system.name).apply()
        _unitSystem.value = system
    }

    fun setBoxSize(size: BoxSize) {
        prefs.edit().putString(KEY_BOX_SIZE, size.name).apply()
        _boxSize.value = size
    }

    companion object {
        private const val PREFS_NAME = "recipesnap_unit_prefs"
        private const val KEY_UNIT_SYSTEM = "measurement_system"
        private const val KEY_BOX_SIZE = "box_size"
    }
}
