package com.recipesnap.app.data.local

import android.content.Context
import android.content.SharedPreferences
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ExploreGroupPrefs(
    val customGroups: List<String> = emptyList(),
    val groupOrder: List<String> = emptyList()
)

class ExploreGroupStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
    }
    private val _state = MutableStateFlow(readPrefs())
    val state: StateFlow<ExploreGroupPrefs> = _state.asStateFlow()

    private fun readPrefs(): ExploreGroupPrefs {
        val raw = prefs.getString(KEY_PREFS_JSON, null) ?: return ExploreGroupPrefs()
        return runCatching {
            json.decodeFromString(ExploreGroupPrefs.serializer(), raw)
        }.getOrDefault(ExploreGroupPrefs())
    }

    private fun persist(updated: ExploreGroupPrefs) {
        prefs.edit()
            .putString(KEY_PREFS_JSON, json.encodeToString(ExploreGroupPrefs.serializer(), updated))
            .apply()
        _state.value = updated
    }

    fun addGroup(name: String, currentVisibleOrder: List<String>) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val current = _state.value
        val key = clean.lowercase(Locale.ROOT)
        val alreadyExists = current.customGroups.any { it.equals(clean, ignoreCase = true) }
        val updatedGroups = if (alreadyExists) {
            current.customGroups
        } else {
            current.customGroups + clean
        }
        val updatedOrder = currentVisibleOrder
            .map { it.lowercase(Locale.ROOT) }
            .toMutableList()
        if (!updatedOrder.contains(key)) {
            updatedOrder.add(key)
        }
        persist(current.copy(customGroups = updatedGroups, groupOrder = updatedOrder))
    }

    fun saveOrder(orderedGroupNames: List<String>) {
        val normalized = orderedGroupNames
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .distinct()
        persist(_state.value.copy(groupOrder = normalized))
    }

    fun removeGroup(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val key = clean.lowercase(Locale.ROOT)
        val current = _state.value
        val updatedGroups = current.customGroups.filterNot {
            it.trim().equals(clean, ignoreCase = true)
        }
        val updatedOrder = current.groupOrder.filterNot {
            it.trim().lowercase(Locale.ROOT) == key
        }
        persist(current.copy(customGroups = updatedGroups, groupOrder = updatedOrder))
    }

    fun mergeRestoredGroups(
        restoredCustomGroups: List<String>,
        restoredGroupOrder: List<String>,
    ) {
        if (restoredCustomGroups.isEmpty() && restoredGroupOrder.isEmpty()) return
        val current = _state.value
        val existingLower = current.customGroups.map { it.trim().lowercase(Locale.ROOT) }.toMutableSet()
        val mergedGroups = current.customGroups.toMutableList()
        for (group in restoredCustomGroups) {
            val clean = group.trim()
            if (clean.isNotEmpty() && existingLower.add(clean.lowercase(Locale.ROOT))) {
                mergedGroups.add(clean)
            }
        }
        val mergedOrder = (current.groupOrder + restoredGroupOrder)
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .distinct()
        persist(current.copy(customGroups = mergedGroups, groupOrder = mergedOrder))
    }

    fun clearAll() {
        persist(ExploreGroupPrefs())
    }

    companion object {
        private const val PREFS_NAME = "recipesnap_explore_groups"
        private const val KEY_PREFS_JSON = "explore_group_prefs_v1"
    }
}
