package com.feldman.ha.appfunctions

/**
 * A setting's metadata and value rules. Pure, so the encoding and validation are unit tested
 * without a device; [AppSettingsRepository] binds each key to where the app stores it.
 */
data class SettingSpec(
    val key: String,
    val title: String,
    val description: String,
    val type: SettingType,
    val options: List<String> = emptyList(),
    val min: String = "",
    val max: String = "",
) {
    fun info(value: String) = SettingInfo(
        key = key,
        title = title,
        description = description,
        type = type.wire,
        options = options,
        min = min,
        max = max,
        value = value,
    )
}

enum class SettingType(val wire: String) {
    BOOLEAN("boolean"),
    INT("int"),
    FLOAT("float"),
    STRING("string"),
    ENUM("enum"),
    COLOR("color"),
    TIME("time"),
    DURATION("duration"),
}

object SettingCodec {

    private val COLOR = Regex("^#([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})$")
    private val TIME = Regex("^([01][0-9]|2[0-3]):[0-5][0-9]$")

    /**
     * Validates [raw] against [spec] and returns it in canonical form. Throws
     * [IllegalArgumentException] with a message that names the allowed values.
     */
    fun normalize(spec: SettingSpec, raw: String): String {
        val value = raw.trim()
        return when (spec.type) {
            SettingType.BOOLEAN -> when (value.lowercase()) {
                "true" -> "true"
                "false" -> "false"
                else -> fail(spec, "true or false")
            }
            SettingType.INT -> {
                val n = value.toLongOrNull() ?: fail(spec, "a whole number${bounds(spec)}")
                spec.min.toLongOrNull()?.let { if (n < it) fail(spec, "a whole number${bounds(spec)}") }
                spec.max.toLongOrNull()?.let { if (n > it) fail(spec, "a whole number${bounds(spec)}") }
                n.toString()
            }
            SettingType.FLOAT -> {
                val n = value.toDoubleOrNull()?.takeIf { it.isFinite() } ?: fail(spec, "a number${bounds(spec)}")
                spec.min.toDoubleOrNull()?.let { if (n < it) fail(spec, "a number${bounds(spec)}") }
                spec.max.toDoubleOrNull()?.let { if (n > it) fail(spec, "a number${bounds(spec)}") }
                n.toString()
            }
            SettingType.ENUM -> spec.options.firstOrNull { it.equals(value, ignoreCase = true) }
                ?: fail(spec, "one of ${spec.options.joinToString(", ")}")
            SettingType.COLOR -> if (COLOR.matches(value)) value.uppercase() else fail(spec, "#RRGGBB or #AARRGGBB")
            SettingType.TIME -> if (TIME.matches(value)) value else fail(spec, "HH:mm")
            SettingType.DURATION -> runCatching { java.time.Duration.parse(value).toString() }
                .getOrElse { fail(spec, "an ISO-8601 duration such as PT5M") }
            SettingType.STRING -> {
                spec.max.toIntOrNull()?.let { if (value.length > it) fail(spec, "text of at most $it characters") }
                if (spec.min == "1" && value.isEmpty()) fail(spec, "non-empty text")
                value
            }
        }
    }

    private fun bounds(spec: SettingSpec): String = when {
        spec.min.isNotEmpty() && spec.max.isNotEmpty() -> " from ${spec.min} to ${spec.max}"
        spec.min.isNotEmpty() -> " of at least ${spec.min}"
        spec.max.isNotEmpty() -> " of at most ${spec.max}"
        else -> ""
    }

    private fun fail(spec: SettingSpec, expected: String): Nothing =
        throw IllegalArgumentException("${spec.key} must be $expected.")

    /** An enum option for a stored grid count, where 0 means "auto". */
    fun gridOption(stored: Int, options: List<String>): String =
        if (stored <= 0) "auto" else stored.toString().takeIf { it in options } ?: "auto"

    /** The stored grid count for an enum option; "auto" is 0. */
    fun gridValue(option: String): Int = if (option == "auto") 0 else option.toInt()
}

/** The settings App Control exposes, by key. Phone sensor keys are added at runtime. */
object AppSettingSpecs {
    /** Seed colours in Motion's order (MotionThemeDefaults.SeedColors); "dynamic" is the wallpaper. */
    val COLOR_NAMES = listOf(
        "rose", "orange", "amber", "yellow", "green", "teal", "blue", "slate", "violet", "lavender", "magenta",
    )

    /** Palette styles with the labels the Appearance page shows, mapped to MaterialKolor's names. */
    val PALETTES = linkedMapOf(
        "neutral" to "Neutral",
        "soft" to "TonalSpot",
        "bright" to "Vibrant",
        "bold" to "Expressive",
    )

    val THEME = SettingSpec("appearance.theme", "Theme", "Follow the system, or always light or dark", SettingType.ENUM, listOf("system", "light", "dark"))
    val OLED = SettingSpec("appearance.oledBlack", "OLED black", "Pure black backgrounds in dark theme", SettingType.BOOLEAN)
    val COLOR = SettingSpec("appearance.color", "Color", "dynamic follows the wallpaper; the rest are fixed seed colors", SettingType.ENUM, listOf("dynamic") + COLOR_NAMES)
    val PALETTE = SettingSpec("appearance.palette", "Palette style", "How strongly the seed color tints the theme; ignored with the dynamic color", SettingType.ENUM, PALETTES.keys.toList())
    val EXPRESSIVE = SettingSpec("appearance.expressiveDesign", "Expressive design", "Tinted cards and widgets, with an accented page canvas", SettingType.BOOLEAN)
    val MOTION = SettingSpec("appearance.motion", "Motion", "How lively animations are", SettingType.ENUM, listOf("none", "low", "medium", "high"))

    val COLUMNS_PORTRAIT = SettingSpec("dashboard.columnsPortrait", "Columns (portrait)", "Dashboard grid columns; auto fits the screen", SettingType.ENUM, listOf("auto", "4", "6", "8"))
    val COLUMNS_LANDSCAPE = SettingSpec("dashboard.columnsLandscape", "Columns (landscape)", "Dashboard grid columns; auto fits the screen", SettingType.ENUM, listOf("auto", "4", "6", "8", "10", "12"))
    val ROWS_PORTRAIT = SettingSpec("dashboard.rowsPortrait", "Rows (portrait)", "Rows per screen height; auto uses the card's own height", SettingType.ENUM, listOf("auto", "3", "4", "5", "6"))
    val ROWS_LANDSCAPE = SettingSpec("dashboard.rowsLandscape", "Rows (landscape)", "Rows per screen height; auto uses the card's own height", SettingType.ENUM, listOf("auto", "2", "3", "4"))

    val SCREENSAVER_ORIENTATION = SettingSpec("screensaver.orientation", "Orientation", "Screensaver orientation; takes effect the next time it starts", SettingType.ENUM, listOf("auto", "portrait", "landscape"))
    val SCREENSAVER_CARD_STYLE = SettingSpec("screensaver.cardStyle", "Cards", "Screensaver card style; takes effect the next time it starts", SettingType.ENUM, listOf("filled", "outlined"))

    val WIDGETS_KEEP_SIZE = SettingSpec("widgets.keepOriginalSize", "Keep original size", "Never enlarge widgets, only shrink to fit", SettingType.BOOLEAN)

    val PHONE_LIVE_UPDATES = SettingSpec("phone.liveUpdates", "Live updates", "Report phone sensor changes as they happen; shows a permanent notification", SettingType.BOOLEAN)
    val PHONE_DEVICE_NAME = SettingSpec("phone.deviceName", "Name in Home Assistant", "Renames this phone's device in Home Assistant", SettingType.STRING, min = "1", max = "64")

    const val PHONE_SENSOR_PREFIX = "phone.sensor."

    val STATIC: List<SettingSpec> = listOf(
        THEME, OLED, COLOR, PALETTE, EXPRESSIVE, MOTION,
        COLUMNS_PORTRAIT, COLUMNS_LANDSCAPE, ROWS_PORTRAIT, ROWS_LANDSCAPE,
        SCREENSAVER_ORIENTATION, SCREENSAVER_CARD_STYLE,
        WIDGETS_KEEP_SIZE,
    )

    /** Phone settings, which the app shows only once the phone is registered with Home Assistant. */
    val PHONE: List<SettingSpec> = listOf(PHONE_LIVE_UPDATES, PHONE_DEVICE_NAME)

    fun sensorSpec(id: String, name: String) = SettingSpec(
        key = PHONE_SENSOR_PREFIX + id,
        title = name,
        description = "Report this phone sensor to Home Assistant",
        type = SettingType.BOOLEAN,
    )

    /** Appearance color option for the stored dynamic flag and seed index. */
    fun colorOption(dynamic: Boolean, seedIndex: Int): String =
        if (dynamic) "dynamic" else COLOR_NAMES.getOrElse(seedIndex) { COLOR_NAMES[6] }

    /** The seed index for a color option, or null for "dynamic". */
    fun seedIndex(option: String): Int? = if (option == "dynamic") null else COLOR_NAMES.indexOf(option).takeIf { it >= 0 }
}
