package com.feldman.ha.appfunctions

import androidx.appfunctions.AppFunctionContext
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.appfunctions.AppFunctionNotSupportedException
import androidx.appfunctions.service.AppFunction

/** App Control's settings trio for Feldman Home. */
class SettingsFunctions(private val repository: AppSettingsRepository) {

    /**
     * Lists every setting the agent may read or change, with its type, allowed values and current
     * value. Keys are grouped: appearance.*, dashboard.*, screensaver.*, widgets.* and phone.*.
     *
     * @param appFunctionContext The context in which the AppFunction is executed.
     * @return Every setting.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun describeSettings(appFunctionContext: AppFunctionContext): List<SettingInfo> =
        repository.specs().map { it.info(repository.read(it.key)) }

    /**
     * Reads settings.
     *
     * @param appFunctionContext The context in which the AppFunction is executed.
     * @param keys Setting keys from describeSettings; omit for all.
     * @return The settings' current values.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun getSettings(appFunctionContext: AppFunctionContext, keys: List<String>? = null): List<SettingValue> {
        val specs = repository.specs()
        val wanted = if (keys.isNullOrEmpty()) specs else keys.map { key -> specs.firstOrNull { it.key == key } ?: unknown(key, specs) }
        return wanted.map { SettingValue(it.key, repository.read(it.key)) }
    }

    /**
     * Changes one setting, as if the user had changed it in the app's settings.
     *
     * @param appFunctionContext The context in which the AppFunction is executed.
     * @param key A key from describeSettings.
     * @param value The new value, as describeSettings' type says.
     * @return The setting's value after the change.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun setSetting(appFunctionContext: AppFunctionContext, key: String, value: String): SettingValue {
        val specs = repository.specs()
        val spec = specs.firstOrNull { it.key == key } ?: unknown(key, specs)
        val normalized = try {
            SettingCodec.normalize(spec, value)
        } catch (e: IllegalArgumentException) {
            throw AppFunctionInvalidArgumentException(e.message ?: "Invalid value for $key.")
        }
        try {
            repository.write(spec.key, normalized)
        } catch (e: SettingUnavailableException) {
            throw AppFunctionNotSupportedException(e.message ?: "$key cannot be changed now.")
        }
        return SettingValue(spec.key, repository.read(spec.key))
    }

    private fun unknown(key: String, specs: List<SettingSpec>): Nothing {
        val groups = specs.map { it.key.substringBeforeLast('.') + ".*" }.distinct().joinToString(", ")
        throw AppFunctionElementNotFoundException("No setting `$key`. Call describeSettings for the keys ($groups).")
    }
}
