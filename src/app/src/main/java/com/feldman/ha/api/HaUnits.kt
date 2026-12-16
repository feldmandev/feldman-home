package com.feldman.ha.api

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Home Assistant's own unit system (Settings → System → General in HA).
 *
 * Climate entities carry no unit of their own: their temperatures are always in the unit system
 * the server is configured with. The app used to assume Celsius, so a Fahrenheit home showed
 * "72 °C". Units come from the server, so they always match what Home Assistant shows.
 */
object HaUnits {
    private const val TAG = "HA_Units"

    /** Placeholder a spec uses where the server's temperature unit belongs. */
    const val TEMPERATURE = "{temperature_unit}"

    private const val KEY_TEMPERATURE = "ha_unit_temperature"
    private const val KEY_LENGTH = "ha_unit_length"
    private const val KEY_SYSTEM = "ha_unit_system_name"
    private const val KEY_FETCHED_AT = "ha_unit_fetched_at"
    private const val REFRESH_AFTER_MS = 6 * 60 * 60 * 1000L

    const val CELSIUS = "°C"
    const val FAHRENHEIT = "°F"

    private val _temperature = MutableStateFlow<String?>(null)
    val temperatureFlow: StateFlow<String?> = _temperature.asStateFlow()

    fun temperature(context: Context): String {
        _temperature.value?.let { return it }
        val stored = HomeAssistantAuth.prefs(context).getString(KEY_TEMPERATURE, null)
        if (stored != null) _temperature.value = stored
        return stored ?: CELSIUS
    }

    fun isFahrenheit(context: Context): Boolean = temperature(context) == FAHRENHEIT

    /** "Metric" or "US customary", as Home Assistant names them; null until first fetched. */
    fun systemName(context: Context): String? =
        HomeAssistantAuth.prefs(context).getString(KEY_SYSTEM, null)

    fun length(context: Context): String? =
        HomeAssistantAuth.prefs(context).getString(KEY_LENGTH, null)

    /** Swaps the [TEMPERATURE] placeholder for the server's unit; other units pass through. */
    fun resolve(context: Context, unit: String?): String? =
        if (unit == TEMPERATURE) temperature(context) else unit

    /** The step Home Assistant's own thermostat card uses when an entity gives none. */
    fun defaultTemperatureStep(context: Context): Double = if (isFahrenheit(context)) 1.0 else 0.5

    fun needsRefresh(context: Context): Boolean {
        val prefs = HomeAssistantAuth.prefs(context)
        val fetchedAt = prefs.getLong(KEY_FETCHED_AT, 0L)
        return prefs.getString(KEY_TEMPERATURE, null) == null ||
            System.currentTimeMillis() - fetchedAt > REFRESH_AFTER_MS
    }

    suspend fun refresh(context: Context, api: HomeAssistantApi? = getStoredApi(context)) {
        api ?: return
        val config = runCatching { api.getConfig() }
            .onFailure { Log.d(TAG, "unit system unavailable: ${it.message}") }
            .getOrNull() ?: return
        val system = config["unit_system"] as? Map<*, *> ?: return
        val temperature = (system["temperature"] as? String)?.takeIf { it.isNotBlank() } ?: return
        val length = system["length"] as? String
        val name = if (temperature == FAHRENHEIT) "US customary" else "Metric"
        HomeAssistantAuth.prefs(context).edit {
            putString(KEY_TEMPERATURE, temperature)
            length?.let { putString(KEY_LENGTH, it) }
            putString(KEY_SYSTEM, name)
            putLong(KEY_FETCHED_AT, System.currentTimeMillis())
        }
        _temperature.value = temperature
    }

    suspend fun refreshIfStale(context: Context, api: HomeAssistantApi? = getStoredApi(context)) {
        if (needsRefresh(context)) refresh(context, api)
    }
}

@Composable
fun rememberHaTemperatureUnit(context: Context): String {
    val unit by HaUnits.temperatureFlow.collectAsState()
    return unit ?: HaUnits.temperature(context)
}
