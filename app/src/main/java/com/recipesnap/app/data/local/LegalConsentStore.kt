package com.recipesnap.app.data.local

import android.content.Context
import android.content.SharedPreferences
import com.recipesnap.app.data.legal.LegalDocuments
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SafetyComplianceState(
    val acceptedEulaVersion: Int = 0,
    val acceptedAtMillis: Long = 0L,
    val allowOnlineLinkDownloads: Boolean = true,
) {
    val hasAcceptedCurrentEula: Boolean
        get() = acceptedEulaVersion >= LegalDocuments.CURRENT_EULA_VERSION
}

/**
 * Persists first-run EULA acceptance version/timestamp and user-facing privacy/safety controls.
 */
class LegalConsentStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(readState())
    val state: StateFlow<SafetyComplianceState> = _state.asStateFlow()

    private fun readState(): SafetyComplianceState = SafetyComplianceState(
        acceptedEulaVersion = prefs.getInt(KEY_EULA_VERSION, 0),
        acceptedAtMillis = prefs.getLong(KEY_ACCEPTED_AT, 0L),
        allowOnlineLinkDownloads = prefs.getBoolean(KEY_ALLOW_ONLINE_LINKS, true),
    )

    fun acceptCurrentEula() {
        val now = System.currentTimeMillis()
        prefs.edit()
            .putInt(KEY_EULA_VERSION, LegalDocuments.CURRENT_EULA_VERSION)
            .putLong(KEY_ACCEPTED_AT, now)
            .apply()
        _state.value = readState()
    }

    fun setAllowOnlineLinkDownloads(allow: Boolean) {
        prefs.edit()
            .putBoolean(KEY_ALLOW_ONLINE_LINKS, allow)
            .apply()
        _state.value = readState()
    }

    companion object {
        private const val PREFS_NAME = "recipesnap_legal_safety"
        private const val KEY_EULA_VERSION = "accepted_eula_version"
        private const val KEY_ACCEPTED_AT = "accepted_eula_at_millis"
        private const val KEY_ALLOW_ONLINE_LINKS = "allow_online_link_downloads"
    }
}
