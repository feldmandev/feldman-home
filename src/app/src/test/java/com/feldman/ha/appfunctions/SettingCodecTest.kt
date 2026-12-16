package com.feldman.ha.appfunctions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SettingCodecTest {

    private fun rejects(spec: SettingSpec, value: String): String {
        try {
            SettingCodec.normalize(spec, value)
        } catch (e: IllegalArgumentException) {
            return e.message.orEmpty()
        }
        fail("$value should be rejected for ${spec.key}")
        error("unreachable")
    }

    @Test
    fun booleanAcceptsTrueAndFalseOnly() {
        assertEquals("true", SettingCodec.normalize(AppSettingSpecs.OLED, " TRUE "))
        assertEquals("false", SettingCodec.normalize(AppSettingSpecs.OLED, "false"))
        assertTrue(rejects(AppSettingSpecs.OLED, "yes").contains("true or false"))
        rejects(AppSettingSpecs.OLED, "1")
    }

    @Test
    fun enumMatchesOptionsIgnoringCaseAndNamesThem() {
        assertEquals("landscape", SettingCodec.normalize(AppSettingSpecs.SCREENSAVER_ORIENTATION, "Landscape"))
        val message = rejects(AppSettingSpecs.SCREENSAVER_ORIENTATION, "sideways")
        assertTrue(message, message.contains("auto, portrait, landscape"))
        assertTrue(message, message.startsWith("screensaver.orientation"))
    }

    @Test
    fun gridEnumsOnlyAllowTheCountsTheUiOffers() {
        assertEquals("auto", SettingCodec.normalize(AppSettingSpecs.COLUMNS_PORTRAIT, "AUTO"))
        assertEquals("8", SettingCodec.normalize(AppSettingSpecs.COLUMNS_PORTRAIT, "8"))
        rejects(AppSettingSpecs.COLUMNS_PORTRAIT, "10")
        assertEquals("12", SettingCodec.normalize(AppSettingSpecs.COLUMNS_LANDSCAPE, "12"))
    }

    @Test
    fun gridValuesRoundTrip() {
        assertEquals("auto", SettingCodec.gridOption(0, AppSettingSpecs.ROWS_PORTRAIT.options))
        assertEquals("5", SettingCodec.gridOption(5, AppSettingSpecs.ROWS_PORTRAIT.options))
        // A stored count the UI no longer offers reads as auto, which is what the page shows.
        assertEquals("auto", SettingCodec.gridOption(7, AppSettingSpecs.ROWS_PORTRAIT.options))
        assertEquals(0, SettingCodec.gridValue("auto"))
        assertEquals(6, SettingCodec.gridValue("6"))
    }

    @Test
    fun numbersRespectBounds() {
        val spec = SettingSpec("x.level", "Level", "", SettingType.INT, min = "1", max = "10")
        assertEquals("7", SettingCodec.normalize(spec, " 7"))
        assertTrue(rejects(spec, "11").contains("from 1 to 10"))
        rejects(spec, "0")
        rejects(spec, "2.5")
        val f = SettingSpec("x.scale", "Scale", "", SettingType.FLOAT, min = "0.5")
        assertEquals("0.75", SettingCodec.normalize(f, "0.75"))
        rejects(f, "0.25")
        rejects(f, "NaN")
    }

    @Test
    fun colorTimeAndDurationEncodings() {
        val color = SettingSpec("x.color", "Color", "", SettingType.COLOR)
        assertEquals("#FF00AA", SettingCodec.normalize(color, "#ff00aa"))
        assertEquals("#80FF00AA", SettingCodec.normalize(color, "#80ff00aa"))
        rejects(color, "red")
        rejects(color, "#FFF")
        val time = SettingSpec("x.time", "Time", "", SettingType.TIME)
        assertEquals("07:05", SettingCodec.normalize(time, "07:05"))
        rejects(time, "7:05")
        rejects(time, "24:00")
        val duration = SettingSpec("x.duration", "Duration", "", SettingType.DURATION)
        assertEquals("PT5M", SettingCodec.normalize(duration, "PT5M"))
        assertEquals("PT1H30M", SettingCodec.normalize(duration, "PT90M"))
        rejects(duration, "5 minutes")
    }

    @Test
    fun deviceNameMustBeShortAndNonEmpty() {
        assertEquals("Kitchen tablet", SettingCodec.normalize(AppSettingSpecs.PHONE_DEVICE_NAME, "  Kitchen tablet "))
        rejects(AppSettingSpecs.PHONE_DEVICE_NAME, "   ")
        rejects(AppSettingSpecs.PHONE_DEVICE_NAME, "x".repeat(65))
    }

    @Test
    fun colorOptionsMapToMotionSeedIndexes() {
        assertEquals("dynamic", AppSettingSpecs.colorOption(dynamic = true, seedIndex = 3))
        assertEquals("blue", AppSettingSpecs.colorOption(dynamic = false, seedIndex = 6))
        assertEquals("rose", AppSettingSpecs.colorOption(dynamic = false, seedIndex = 0))
        // Out of range falls back to Motion's default seed (6).
        assertEquals("blue", AppSettingSpecs.colorOption(dynamic = false, seedIndex = 99))
        assertNull(AppSettingSpecs.seedIndex("dynamic"))
        assertEquals(10, AppSettingSpecs.seedIndex("magenta"))
        assertEquals(11, AppSettingSpecs.COLOR_NAMES.size)
    }

    @Test
    fun keysAreUniqueStableAndDescribed() {
        val all = AppSettingSpecs.STATIC + AppSettingSpecs.PHONE + AppSettingSpecs.sensorSpec("battery_level", "Battery level")
        assertEquals(all.size, all.map { it.key }.toSet().size)
        all.forEach { spec ->
            assertTrue(spec.key, Regex("^[a-z]+(\\.[a-zA-Z_]+)+$").matches(spec.key))
            assertTrue(spec.key, spec.title.isNotBlank())
            if (spec.type == SettingType.ENUM) assertTrue(spec.key, spec.options.isNotEmpty())
            else assertTrue(spec.key, spec.options.isEmpty())
        }
        assertEquals("phone.sensor.battery_level", AppSettingSpecs.sensorSpec("battery_level", "Battery").key)
        assertEquals(listOf("neutral", "soft", "bright", "bold"), AppSettingSpecs.PALETTE.options)
    }

    @Test
    fun infoCarriesTheWireType() {
        val info = AppSettingSpecs.THEME.info("dark")
        assertEquals("enum", info.type)
        assertEquals("dark", info.value)
        assertEquals(listOf("system", "light", "dark"), info.options)
    }
}
