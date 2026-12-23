package com.tigerplayer.data.model

/**
 * Operational state for an integrated remote API endpoint.
 * Never holds or exposes secret API keys or OAuth tokens.
 */
enum class ApiHealthState(val label: String) {
    UNKNOWN("Not Checked"),
    CHECKING("Checking..."),
    HEALTHY("Online"),
    DEGRADED("Degraded"),
    UNCONFIGURED("Key Missing"),
    UNREACHABLE("Offline")
}

/**
 * Read-only health snapshot for a single API integration displayed in Settings.
 */
data class ApiEndpointStatus(
    val id: String,
    val name: String,
    val category: String,
    val endpointHost: String,
    val keyRequired: Boolean,
    val isConfigured: Boolean,
    val healthState: ApiHealthState = if (keyRequired && !isConfigured) ApiHealthState.UNCONFIGURED else ApiHealthState.UNKNOWN,
    val latencyMs: Long? = null,
    val detail: String = if (keyRequired && !isConfigured) "Missing build key" else "Tap check to verify"
)

/**
 * Returns true only when a BuildConfig API credential field contains a non-placeholder value.
 * Never logs or returns the raw value.
 */
fun isConfiguredBuildKey(rawValue: String?): Boolean {
    val trimmed = rawValue?.trim().orEmpty()
    if (trimmed.isEmpty()) return false
    val upper = trimmed.uppercase()
    if (upper.startsWith("MISSING") || upper == "PLACEHOLDER" || upper == "YOUR_KEY_HERE" || upper == "NULL") {
        return false
    }
    return true
}
