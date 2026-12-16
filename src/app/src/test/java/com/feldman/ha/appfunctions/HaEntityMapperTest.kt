package com.feldman.ha.appfunctions

import com.feldman.ha.data.HAEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class HaEntityMapperTest {

    private val kitchen = HaArea("kitchen", "Kitchen", listOf("light.kitchen", "sensor.kitchen_temp"))
    private val office = HaArea("office", "Office", listOf("light.desk"))

    // Gson decodes JSON numbers in `Any` positions as Double; the mapper must print them cleanly.
    private val light = HAEntity(
        "light.kitchen", "on", mapOf(
            "friendly_name" to "Kitchen Light",
            "brightness" to 180.0,
            "rgb_color" to listOf(255.0, 200.0, 150.0),
            "supported_features" to 44.0,
            "entity_picture" to "/api/image?token=secret",
        )
    )
    private val camera = HAEntity(
        "camera.door", "idle", mapOf("access_token" to "abc", "friendly_name" to "Door", "brand" to "X")
    )
    private val unnamed = HAEntity("sensor.kitchen_temp", "21.5", mapOf("unit_of_measurement" to "°C"))

    @Test
    fun listingKeepsOnlyKeyAttributes() {
        val info = HaEntityMapper.toEntityInfo(light, kitchen, allAttributes = false)
        assertEquals("light.kitchen", info.entityId)
        assertEquals("Kitchen Light", info.name)
        assertEquals("on", info.state)
        assertEquals("light", info.domain)
        assertEquals("kitchen", info.areaId)
        assertEquals("Kitchen", info.areaName)
        assertEquals(
            listOf(EntityAttribute("brightness", "180"), EntityAttribute("rgb_color", "[255,200,150]")),
            info.attributes,
        )
    }

    @Test
    fun fullReadKeepsEveryAttributeButSecretsAndName() {
        val info = HaEntityMapper.toEntityInfo(light, null, allAttributes = true)
        assertEquals(listOf("brightness", "rgb_color", "supported_features"), info.attributes.map { it.name })
        assertEquals("", info.areaId)
        val cam = HaEntityMapper.toEntityInfo(camera, null, allAttributes = true)
        assertEquals(listOf(EntityAttribute("brand", "X")), cam.attributes)
    }

    @Test
    fun nameFallsBackToTheId() {
        assertEquals("sensor.kitchen_temp", HaEntityMapper.toEntityInfo(unnamed, null, false).name)
    }

    @Test
    fun valuesEncodeAsTextOrJson() {
        assertEquals("21.5", HaEntityMapper.encodeValue(21.5))
        assertEquals("3", HaEntityMapper.encodeValue(3.0))
        assertEquals("7", HaEntityMapper.encodeValue(7))
        assertEquals("true", HaEntityMapper.encodeValue(true))
        assertEquals("", HaEntityMapper.encodeValue(null))
        assertEquals("{\"a\":[1,\"b\"]}", HaEntityMapper.encodeValue(mapOf("a" to listOf(1.0, "b"))))
    }

    @Test
    fun filtersCombine() {
        val index = HaEntityMapper.areaIndex(listOf(kitchen, office))
        fun match(e: HAEntity, domain: String? = null, area: String? = null, search: String? = null) =
            HaEntityMapper.matches(e, index[e.entity_id], domain, area, search)

        assertTrue(match(light))
        assertTrue(match(light, domain = "LIGHT"))
        assertFalse(match(light, domain = "switch"))
        assertTrue(match(light, area = "kitchen"))
        assertTrue(match(light, area = "Kitchen"))
        assertFalse(match(light, area = "office"))
        assertFalse(match(camera, area = "kitchen"))
        assertTrue(match(light, search = "kitchen l"))
        assertTrue(match(unnamed, search = "TEMP"))
        assertFalse(match(light, search = "desk"))
        assertTrue(match(light, domain = "light", area = "kitchen", search = "light"))
        assertTrue(match(light, domain = " ", area = "", search = ""))
    }

    @Test
    fun firstAreaWinsInTheIndex() {
        val dup = HaArea("other", "Other", listOf("light.kitchen"))
        assertEquals("kitchen", HaEntityMapper.areaIndex(listOf(kitchen, dup))["light.kitchen"]?.id)
    }

    @Test
    fun serviceDataParsesToPlainValues() {
        val data = HaEntityMapper.parseServiceData("""{"brightness_pct": 40, "transition": 1.5, "flash": "short", "rgb_color": [1, 2, 3], "x": null, "on": true}""")
        assertEquals(40L, data["brightness_pct"])
        assertEquals(1.5, data["transition"])
        assertEquals("short", data["flash"])
        assertEquals(listOf(1L, 2L, 3L), data["rgb_color"])
        assertEquals(true, data["on"])
        assertFalse(data.containsKey("x"))
        assertEquals(emptyMap<String, Any>(), HaEntityMapper.parseServiceData(null))
        assertEquals(emptyMap<String, Any>(), HaEntityMapper.parseServiceData("  "))
    }

    @Test
    fun serviceDataMustBeAnObject() {
        listOf("[1,2]", "40", "{not json").forEach { raw ->
            try {
                HaEntityMapper.parseServiceData(raw)
                fail("$raw should be rejected")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message, e.message!!.contains("JSON"))
            }
        }
    }

    @Test
    fun serviceBodyTargetsOneOrManyEntities() {
        assertEquals(mapOf("entity_id" to "light.a"), HaEntityMapper.serviceBody(listOf("light.a"), emptyMap()))
        assertEquals(
            mapOf("brightness_pct" to 10L, "entity_id" to listOf("light.a", "light.b")),
            HaEntityMapper.serviceBody(listOf("light.a", "light.b"), mapOf("brightness_pct" to 10L)),
        )
        // The explicit target replaces an entity_id smuggled into data.
        assertEquals(mapOf("entity_id" to "light.a"), HaEntityMapper.serviceBody(listOf("light.a"), mapOf("entity_id" to "lock.door")))
        assertEquals(mapOf("x" to 1L), HaEntityMapper.serviceBody(emptyList(), mapOf("x" to 1L)))
    }

    @Test
    fun entityIdsAreNormalized() {
        assertEquals(listOf("light.a", "light.b"), HaEntityMapper.normalizeEntityIds(listOf(" light.a", "light.b, light.a", "")))
        assertEquals(emptyList<String>(), HaEntityMapper.normalizeEntityIds(null))
    }

    @Test
    fun idsAndServiceNamesAreValidated() {
        assertTrue(HaEntityMapper.isEntityId("light.kitchen_1"))
        assertFalse(HaEntityMapper.isEntityId("Light.Kitchen"))
        assertFalse(HaEntityMapper.isEntityId("light"))
        assertFalse(HaEntityMapper.isEntityId("light.kitchen/../x"))
        assertTrue(HaEntityMapper.isServiceName("turn_on"))
        assertFalse(HaEntityMapper.isServiceName("turn on"))
        assertFalse(HaEntityMapper.isServiceName("../states"))
    }

    @Test
    fun areasTemplateOutputParses() {
        val areas = HaEntityMapper.parseAreas(
            """ [{"id": "kitchen", "name": "Kitchen", "entities": ["light.kitchen"]}, {"id": "hall", "name": null, "entities": []}] """
        )
        assertEquals(listOf(HaArea("kitchen", "Kitchen", listOf("light.kitchen")), HaArea("hall", "hall", emptyList())), areas)
        assertEquals(emptyList<HaArea>(), HaEntityMapper.parseAreas(""))
        assertEquals(emptyList<HaArea>(), HaEntityMapper.parseAreas("error"))
    }

    @Test
    fun toggleUsesEachDomainsOwnAction() {
        fun svc(id: String, state: String = "off") = HaEntityMapper.toggleService(HAEntity(id, state, emptyMap()))
        assertEquals("light" to "toggle", svc("light.a"))
        assertEquals("lock" to "unlock", svc("lock.door", "locked"))
        assertEquals("lock" to "lock", svc("lock.door", "unlocked"))
        assertEquals("scene" to "turn_on", svc("scene.movie"))
        assertEquals("button" to "press", svc("button.restart"))
        assertEquals("cover" to "toggle", svc("cover.garage"))
        assertEquals("homeassistant" to "toggle", svc("climate.ac"))
    }
}
