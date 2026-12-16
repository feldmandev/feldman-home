package com.feldman.ha.appfunctions

import android.content.Context
import androidx.core.content.edit
import com.feldman.ha.api.HomeAssistantAuth
import com.feldman.ha.mobile.MobileAppRegistration
import com.feldman.ha.mobile.MobileAppSensorService
import com.feldman.ha.mobile.MobileAppSensorUpdateWorker
import com.feldman.ha.mobile.MobileAppSensors
import com.feldman.ha.ui.cards.CardBackgroundSetting
import com.feldman.ha.ui.cards.ExpressiveCanvasSetting
import com.feldman.ha.ui.standby.HomeStandbyCardStyle
import com.feldman.ha.ui.standby.HomeStandbyOrientation
import com.feldman.ha.ui.standby.HomeStandbyPreferences
import com.feldman.ha.widgets.WidgetRefreshScheduler
import com.feldman.motion.MotionLevel
import com.feldman.motion.MotionThemeRepository
import com.materialkolor.PaletteStyle
import kotlinx.coroutines.flow.first

/** Thrown when a setting exists but cannot be changed right now; the message says why. */
class SettingUnavailableException(message: String) : Exception(message)

/**
 * Binds App Control's setting keys to the stores the app's settings pages write, through the
 * same holders those pages use (MotionThemeRepository, the standby and card-surface settings,
 * the sensor registry), so the app reacts as if the user had changed them.
 */
class AppSettingsRepository(private val context: Context) {

    private val theme by lazy { MotionThemeRepository(context) }
    private val haPrefs get() = HomeAssistantAuth.prefs(context)

    private fun phoneRegistered() = MobileAppRegistration.isRegistered(context)

    /** Every setting the app's settings UI currently offers. */
    fun specs(): List<SettingSpec> = buildList {
        addAll(AppSettingSpecs.STATIC)
        if (phoneRegistered()) addAll(AppSettingSpecs.PHONE)
        MobileAppSensors.definitions.forEach { add(AppSettingSpecs.sensorSpec(it.id, it.name)) }
    }

    /** The spec for [key], or null when the app has no such setting. */
    fun spec(key: String): SettingSpec? = specs().firstOrNull { it.key == key }

    suspend fun read(key: String): String = when (key) {
        AppSettingSpecs.THEME.key -> AppSettingSpecs.THEME.options[theme.themeMode.first().coerceIn(0, 2)]
        AppSettingSpecs.OLED.key -> theme.oledBlack.first().toString()
        AppSettingSpecs.COLOR.key -> AppSettingSpecs.colorOption(theme.dynamicColor.first(), theme.themeColor.first())
        AppSettingSpecs.PALETTE.key -> {
            val style = theme.paletteStyle.first().name
            AppSettingSpecs.PALETTES.entries.firstOrNull { it.value == style }?.key ?: "bright"
        }
        AppSettingSpecs.EXPRESSIVE.key ->
            (CardBackgroundSetting.useSecondary(context) && ExpressiveCanvasSetting.isEnabled(context)).toString()
        AppSettingSpecs.MOTION.key -> AppSettingSpecs.MOTION.options[theme.motionLevel.first().id.coerceIn(0, 3)]

        AppSettingSpecs.COLUMNS_PORTRAIT.key -> grid("grid_columns_portrait", AppSettingSpecs.COLUMNS_PORTRAIT)
        AppSettingSpecs.COLUMNS_LANDSCAPE.key -> grid("grid_columns_landscape", AppSettingSpecs.COLUMNS_LANDSCAPE)
        AppSettingSpecs.ROWS_PORTRAIT.key -> grid("grid_rows_portrait", AppSettingSpecs.ROWS_PORTRAIT)
        AppSettingSpecs.ROWS_LANDSCAPE.key -> grid("grid_rows_landscape", AppSettingSpecs.ROWS_LANDSCAPE)

        AppSettingSpecs.SCREENSAVER_ORIENTATION.key -> HomeStandbyPreferences.orientation(context).name.lowercase()
        AppSettingSpecs.SCREENSAVER_CARD_STYLE.key -> HomeStandbyPreferences.cardStyle(context).name.lowercase()

        AppSettingSpecs.WIDGETS_KEEP_SIZE.key -> haPrefs.getBoolean("widget_no_enlarge", false).toString()

        AppSettingSpecs.PHONE_LIVE_UPDATES.key -> MobileAppSensorService.isEnabled(context).toString()
        AppSettingSpecs.PHONE_DEVICE_NAME.key -> MobileAppRegistration.deviceName(context)

        else -> {
            val sensor = sensorFor(key) ?: throw IllegalArgumentException("Unknown setting $key.")
            MobileAppSensors.isEnabled(context, sensor).toString()
        }
    }

    /** Stores [value], already normalized by [SettingCodec]. */
    suspend fun write(key: String, value: String) {
        when (key) {
            AppSettingSpecs.THEME.key -> theme.setThemeMode(AppSettingSpecs.THEME.options.indexOf(value))
            AppSettingSpecs.OLED.key -> theme.setOledBlack(value.toBoolean())
            AppSettingSpecs.COLOR.key -> {
                val seed = AppSettingSpecs.seedIndex(value)
                if (seed == null) {
                    theme.setDynamicColor(true)
                } else {
                    // The Appearance page's order: leave dynamic color, then pick the seed.
                    theme.setDynamicColor(false)
                    theme.setThemeColor(seed)
                }
            }
            AppSettingSpecs.PALETTE.key -> {
                val name = AppSettingSpecs.PALETTES.getValue(value)
                theme.setPaletteStyle(PaletteStyle.entries.first { it.name == name })
            }
            AppSettingSpecs.EXPRESSIVE.key -> {
                val enabled = value.toBoolean()
                CardBackgroundSetting.setUseSecondary(context, enabled)
                ExpressiveCanvasSetting.setEnabled(context, enabled)
                theme.setExpressiveDesign(enabled)
            }
            AppSettingSpecs.MOTION.key -> theme.setMotionLevel(MotionLevel.from(AppSettingSpecs.MOTION.options.indexOf(value)))

            AppSettingSpecs.COLUMNS_PORTRAIT.key -> setGrid("grid_columns_portrait", value)
            AppSettingSpecs.COLUMNS_LANDSCAPE.key -> setGrid("grid_columns_landscape", value)
            AppSettingSpecs.ROWS_PORTRAIT.key -> setGrid("grid_rows_portrait", value)
            AppSettingSpecs.ROWS_LANDSCAPE.key -> setGrid("grid_rows_landscape", value)

            AppSettingSpecs.SCREENSAVER_ORIENTATION.key ->
                HomeStandbyPreferences.setOrientation(context, HomeStandbyOrientation.valueOf(value.uppercase()))
            AppSettingSpecs.SCREENSAVER_CARD_STYLE.key ->
                HomeStandbyPreferences.setCardStyle(context, HomeStandbyCardStyle.valueOf(value.uppercase()))

            AppSettingSpecs.WIDGETS_KEEP_SIZE.key -> {
                haPrefs.edit { putBoolean("widget_no_enlarge", value.toBoolean()) }
                WidgetRefreshScheduler.updateAllProviders(context)
            }

            AppSettingSpecs.PHONE_LIVE_UPDATES.key -> {
                requireRegistered()
                MobileAppSensorService.setEnabled(context, value.toBoolean())
            }
            AppSettingSpecs.PHONE_DEVICE_NAME.key -> {
                requireRegistered()
                try {
                    MobileAppRegistration.setDeviceName(context, value)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    throw SettingUnavailableException("Could not rename the phone in Home Assistant (${e.javaClass.simpleName}).")
                }
            }

            else -> {
                val sensor = sensorFor(key) ?: throw IllegalArgumentException("Unknown setting $key.")
                val enabled = value.toBoolean()
                if (enabled && !MobileAppSensors.hasRequiredPermissions(context, sensor)) {
                    throw SettingUnavailableException(
                        "${sensor.name} needs a permission Feldman Home does not have; enable it from the app's Phone settings."
                    )
                }
                MobileAppSensors.setEnabled(context, sensor.id, enabled)
                // The Phone page re-sends the sensor set so Home Assistant matches what is on screen.
                if (phoneRegistered()) MobileAppSensorUpdateWorker.enqueueNow(context, fullSync = true)
            }
        }
    }

    private fun requireRegistered() {
        if (!phoneRegistered()) {
            throw SettingUnavailableException("This phone is not registered with Home Assistant; register it from the app's Phone settings.")
        }
    }

    private fun sensorFor(key: String) = key.takeIf { it.startsWith(AppSettingSpecs.PHONE_SENSOR_PREFIX) }
        ?.removePrefix(AppSettingSpecs.PHONE_SENSOR_PREFIX)
        ?.let { id -> MobileAppSensors.definitions.firstOrNull { it.id == id } }

    private fun grid(prefKey: String, spec: SettingSpec) =
        SettingCodec.gridOption(haPrefs.getInt(prefKey, 0), spec.options)

    private fun setGrid(prefKey: String, option: String) {
        haPrefs.edit { putInt(prefKey, SettingCodec.gridValue(option)) }
    }
}
