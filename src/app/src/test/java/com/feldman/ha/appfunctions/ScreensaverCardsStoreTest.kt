package com.feldman.ha.appfunctions

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreensaverCardsStoreTest {

    private class MapStore(initial: Map<String, String> = emptyMap()) : CardsKeyValueStore {
        val values = HashMap(initial)
        override fun getString(key: String): String? = values[key]
        override fun putStrings(values: Map<String, String?>) {
            values.forEach { (k, v) -> if (v == null) this.values.remove(k) else this.values[k] = v }
        }
    }

    private fun store(initial: Map<String, String> = emptyMap()): Pair<MapStore, ScreensaverCardsStore> {
        val kv = MapStore(initial)
        return kv to ScreensaverCardsStore(kv) { mapOf("clock_show_seconds" to false, "card_span_x" to 2) }
    }

    @Test
    fun listsEveryKindWithNamesPagesAndCells() {
        val (_, cards) = store(
            mapOf(
                "selected_entities" to "light.a,sensor.t",
                "selected_entities_land" to "sensor.t,climate.ac",
                "entity_instance_ids_v1" to "light.a#1234abcd",
                "button_card_ids_v2" to "button.x",
                "clock_card_ids_v1" to "clock.card_default",
                "camera_card_ids_v2" to "camera.card_1",
                "card_cfg_v2" to """{"button.x":{"label":"Go"},"camera.card_1":{"camera_name":"Porch"}}""",
                "entity_names" to """{"sensor.t":"Temp"}""",
                "pages_v1" to """[{"id":"p1","title":"One"},{"id":"p2","title":"Two"}]""",
                "card_page_v1" to """{"light.a":"p2"}""",
                "dashboard_grid_v1" to """{"ent:light.a":"0,3","ent:clock.card_default":"2,0"}""",
                "dashboard_grid_land_v1" to """{"ent:light.a":"4,1"}""",
            )
        )
        val list = cards.list(mapOf("light.a" to "Lamp"))
        assertEquals(
            listOf("light.a", "sensor.t", "climate.ac", "light.a#1234abcd", "button.x", "camera.card_1", "clock.card_default"),
            list.map { it.itemId },
        )
        assertEquals(listOf("entity", "entity", "entity", "entity_copy", "button", "camera", "clock"), list.map { it.kind })
        val lamp = list[0]
        assertEquals("Lamp", lamp.name)
        assertEquals("p2", lamp.pageId)
        assertEquals(0 to 3, lamp.portrait)
        assertEquals(4 to 1, lamp.landscape)
        assertEquals("Temp", list[1].name)
        assertEquals("p1", list[1].pageId)
        assertNull(list[1].portrait)
        assertEquals("light.a", list[3].entityId)
        assertEquals("Go", list[4].name)
        assertEquals("Porch", list[5].name)
        assertEquals("Clock", list[6].name)
        assertEquals("", list[6].entityId)
    }

    @Test
    fun firstCardOfAnEntityJoinsBothOrientations() {
        val (kv, cards) = store(mapOf("selected_entities" to "light.a"))
        assertEquals("fan.b", cards.addEntity("fan.b"))
        assertEquals("light.a,fan.b", kv.values["selected_entities"])
        // The absent landscape list meant "same as portrait"; it must keep light.a.
        assertEquals("light.a,fan.b", kv.values["selected_entities_land"])
        assertEquals("""{"fan.b":"home"}""", kv.values["card_page_v1"])
    }

    @Test
    fun secondCardOfAnEntityIsACopyWithItsConfig() {
        val (kv, cards) = store(
            mapOf(
                "selected_entities" to "light.a",
                "card_cfg_v2" to """{"light.a":{"card_span_x":4.0}}""",
                "pages_v1" to """[{"id":"p1","title":"One"},{"id":"p2","title":"Two"}]""",
                "active_page_v1" to "p2",
            )
        )
        val id = cards.addEntity("light.a")
        assertTrue(id, Regex("^light\\.a#[0-9a-f]{8}$").matches(id))
        assertEquals(id, kv.values["entity_instance_ids_v1"])
        assertEquals("light.a", kv.values["selected_entities"])
        val cfg = Json.parseToJsonElement(kv.values["card_cfg_v2"]!!).jsonObject
        assertEquals(cfg["light.a"], cfg[id])
        assertEquals("""{"$id":"p2"}""", kv.values["card_page_v1"])
    }

    @Test
    fun clockGetsDefaultConfig() {
        val (kv, cards) = store()
        val id = cards.addClock()
        assertTrue(id.startsWith("clock.card_"))
        assertEquals(id, kv.values["clock_card_ids_v1"])
        val cfg = Json.parseToJsonElement(kv.values["card_cfg_v2"]!!).jsonObject[id]!!.jsonObject
        assertEquals("2", cfg["card_span_x"].toString())
        assertEquals("false", cfg["clock_show_seconds"].toString())
    }

    @Test
    fun removeEntityKeepsOtherLandscapeCardsAndClearsItsCells() {
        val (kv, cards) = store(
            mapOf(
                "selected_entities" to "light.a,fan.b",
                "card_page_v1" to """{"light.a":"home","fan.b":"home"}""",
                "dashboard_grid_v1" to """{"ent:light.a":"0,0","ent:fan.b":"2,0"}""",
            )
        )
        assertTrue(cards.remove("light.a"))
        assertEquals("fan.b", kv.values["selected_entities"])
        assertEquals("fan.b", kv.values["selected_entities_land"])
        assertEquals("""{"fan.b":"home"}""", kv.values["card_page_v1"])
        assertEquals("""{"ent:fan.b":"2,0"}""", kv.values["dashboard_grid_v1"])
        assertFalse(kv.values.containsKey("dashboard_grid_land_v1"))
        assertFalse(cards.remove("light.a"))
    }

    @Test
    fun removeSyntheticCardDropsConfigAndName() {
        val (kv, cards) = store(
            mapOf(
                "clock_card_ids_v1" to "clock.card_1,clock.card_2",
                "card_cfg_v2" to """{"clock.card_1":{"a":1},"clock.card_2":{"b":2}}""",
                "entity_names" to """{"clock.card_1":"Kitchen clock"}""",
            )
        )
        assertTrue(cards.remove("clock.card_1"))
        assertEquals("clock.card_2", kv.values["clock_card_ids_v1"])
        assertEquals("""{"clock.card_2":{"b":2}}""", kv.values["card_cfg_v2"])
        assertEquals("{}", kv.values["entity_names"])
    }

    @Test
    fun moveWritesTheRequestedOrientations() {
        val (kv, cards) = store(
            mapOf("selected_entities" to "light.a", "dashboard_grid_v1" to """{"ent:light.a":"0,0"}""")
        )
        assertTrue(cards.move("light.a", 2, 5, ScreensaverCardsStore.Orientation.LANDSCAPE))
        assertEquals("""{"ent:light.a":"0,0"}""", kv.values["dashboard_grid_v1"])
        assertEquals("""{"ent:light.a":"2,5"}""", kv.values["dashboard_grid_land_v1"])
        assertTrue(cards.move("light.a", 1, 1, ScreensaverCardsStore.Orientation.BOTH))
        assertEquals(1 to 1, cards.list().single().portrait)
        assertEquals(1 to 1, cards.list().single().landscape)
        assertFalse(cards.move("light.zzz", 0, 0, ScreensaverCardsStore.Orientation.BOTH))
    }

    @Test
    fun corruptStorageReadsAsEmpty() {
        val (_, cards) = store(mapOf("selected_entities" to "light.a", "card_cfg_v2" to "{", "dashboard_grid_v1" to "[]"))
        val card = cards.list().single()
        assertEquals("light.a", card.name)
        assertNull(card.portrait)
    }
}
