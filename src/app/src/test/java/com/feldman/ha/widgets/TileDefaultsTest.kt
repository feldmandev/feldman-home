package com.feldman.ha.widgets

import com.feldman.ha.data.HAEntity
import com.feldman.ha.ui.cards.evaluateSupported
import org.junit.Assert.*
import org.junit.Test

class TileDefaultsTest {
    private fun climate(): WidgetSpec {
        WidgetDefinitions.registerAll()
        return requireNotNull(WidgetRegistry.spec("climate"))
    }

    @Test fun climateStartsWithBasicRowsOnly() {
        assertEquals(listOf("current_temperature", "temperature", "hvac_mode", "fan_mode"), configuredTileRows(climate(), null))
    }

    @Test fun savedRowsNeverAppendNewlySupportedControls() {
        val saved = listOf("hvac_mode", "temperature")
        assertEquals(saved, configuredTileRows(climate(), saved))
        assertEquals(emptyList<String>(), configuredTileRows(climate(), emptyList()))
        assertEquals(listOf("temperature"), configuredTileRows(climate(), saved, listOf("hvac_mode")))
    }

    @Test fun optionalRowsAndCustomRowsCanBeExplicitlySelected() {
        val saved = listOf("preset_mode", "custom_light", "temperature")
        assertEquals(saved, configuredTileRows(climate(), saved, customIds = listOf("custom_light")))
    }

    @Test fun climateModeDefaultsExcludeAutoAndSpecialModes() {
        val ids = listOf("off", "auto", "cool", "heat_cool", "heat", "dry", "fan_only")
        assertEquals(listOf("off", "cool", "heat"), defaultPickerOptionIds("hvac_mode", ids))
    }

    @Test fun fanDefaultsIncludeActualSpeedsWithoutAuto() {
        assertEquals(listOf("low", "med", "high"), defaultPickerOptionIds("fan_mode", listOf("auto", "quiet", "low", "med", "high", "turbo")))
        assertEquals(listOf("1", "2", "25%"), defaultPickerOptionIds("fan_mode", listOf("auto", "1", "2", "25%")))
    }

    @Test fun savedOptionSelectionAndOrderSurviveNewCapabilities() {
        val options = listOf("auto", "low", "med", "high", "turbo").map { PickerOptionSpec(it, it) }
        val config = mapOf<String, Any>(
            "picker_visible:fan_mode" to listOf("high", "medium"),
            "picker_order:fan_mode" to listOf("high", "medium", "low")
        )
        assertEquals(listOf("high", "med"), configuredPickerOptions("fan_mode", options, config).map { it.id })
        assertTrue(configuredPickerOptions("fan_mode", options, mapOf("picker_visible:fan_mode" to emptyList<String>())).isEmpty())
    }

    @Test fun deviceOptionIdsArePreservedForServiceCalls() {
        val builtIns = listOf(PickerOptionSpec("auto", "Auto"), PickerOptionSpec("medium", "Medium"))
        val merged = mergePickerOptions("fan_mode", builtIns, listOf("med", "high")) { PickerOptionSpec(it, it) }
        assertEquals(listOf("med", "high"), merged.map { it.id })
        assertEquals("Medium", merged.first().label)
    }

    @Test fun explicitFanOrderIsNotReplacedByCanonicalSorting() {
        assertEquals(listOf("high", "med", "low", "auto"), orderPickerOptionIds("fan_mode", listOf("auto", "low", "med", "high"), listOf("high", "medium", "low")))
    }

    @Test fun valveActionsRespectIndividualCapabilities() {
        WidgetDefinitions.registerAll()
        val spec = requireNotNull(WidgetRegistry.spec("valve"))
        val entity = HAEntity("valve.test", "closed", mapOf("supported_features" to 2))
        val controls = spec.rows.filterIsInstance<ButtonsRowSpec>().single()
        assertEquals(listOf("close_valve"), controls.buttons.filter { evaluateSupported(it.supportedIf, entity) }.map { it.action })
        assertFalse(evaluateSupported(spec.rows.filterIsInstance<SliderRowSpec>().single().supportedIf, entity))
    }

    @Test fun effectsAndVacuumSpeedsUseDeviceOptionsWithoutChangingDefaults() {
        WidgetDefinitions.registerAll()
        listOf(Triple("light", "effect", "effect_list"), Triple("vacuum", "fan_speed", "fan_speed_list")).forEach { (domain, rowId, attribute) ->
            val spec = requireNotNull(WidgetRegistry.spec(domain))
            val row = spec.rows.filterIsInstance<PickerRowSpec>().single { it.id == rowId }
            val entity = HAEntity("$domain.test", "on", mapOf(attribute to listOf("Quiet mode", "Turbo"), "supported_features" to 36))
            assertEquals(listOf("Quiet mode", "Turbo"), com.feldman.ha.ui.cards.pickerOptionsForEntity(row, entity).map { it.id })
            assertFalse(rowId in configuredTileRows(spec, null))
            assertEquals(listOf(rowId), configuredTileRows(spec, listOf(rowId)))
            assertNotNull(spec.actions.calls["pick:$rowId"])
        }
    }

    @Test fun onOffLightNeverExposesBrightnessControls() {
        WidgetDefinitions.registerAll()
        val spec = requireNotNull(WidgetRegistry.spec("light"))
        val entity = HAEntity("light.test", "on", mapOf("supported_color_modes" to listOf("onoff")))
        val brightnessRows = spec.rows.filter { it.id == "brightness_pct" }
        assertEquals(2, brightnessRows.size)
        assertTrue(brightnessRows.all { !evaluateSupported(it.supportedIf, entity) })
    }

    @Test fun rapidUpdatesKeepFinalStateForEveryEntity() {
        val pending = LatestWidgetStates()
        pending.offer(HAEntity("lock.test", "unlocking", emptyMap()))
        pending.offer(HAEntity("light.test", "on", emptyMap()))
        pending.offer(HAEntity("lock.test", "unlocked", emptyMap()))
        assertEquals(mapOf("lock.test" to "unlocked", "light.test" to "on"),
            pending.drain().associate { it.entity_id to it.state })
        assertTrue(pending.isEmpty())
        pending.offer(HAEntity("lock.test", "locked", emptyMap()))
        assertEquals("locked", pending.drain().single().state)
    }

    @Test fun builtInSwitchActionResolvesWithoutCustomConfiguration() {
        WidgetDefinitions.registerAll()
        val spec = requireNotNull(WidgetRegistry.spec("switch"))
        val feature = requireNotNull(resolveWidgetCustomFeature(spec, emptyList(), "switch"))
        assertEquals("homeassistant" to "toggle", customFeatureService(feature))
        assertEquals(mapOf("entity_id" to "switch.test"), buildCustomFeatureBody(feature, "switch.test"))
        assertNull(resolveWidgetCustomFeature(spec, emptyList(), "missing"))
    }

    @Test fun missingCapabilitiesDoNotImplySupportWhileOffline() {
        val offline = HAEntity("climate.test", "unavailable", emptyMap())
        assertFalse(evaluateSupported(SupportedLogic("supported_features", bitmask = 8), offline))
        assertFalse(evaluateSupported(SupportedLogic("fan_modes", contains = "auto"), offline))
        val light = HAEntity("light.test", "on", mapOf("supported_color_modes" to listOf("rgb")))
        assertTrue(evaluateSupported(SupportedLogic("supported_color_modes", containsAny = listOf("brightness", "rgb")), light))
    }
}
