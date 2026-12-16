package com.feldman.ha.appfunctions

import android.content.SharedPreferences
import androidx.core.content.edit
import com.feldman.ha.ui.pages.newClockCardConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

/** The string store the dashboard keeps its cards in (a SharedPreferences file in the app). */
interface CardsKeyValueStore {
    fun getString(key: String): String?
    fun putStrings(values: Map<String, String?>)
}

class SharedPreferencesCardsStore(private val prefs: SharedPreferences) : CardsKeyValueStore {
    override fun getString(key: String): String? = prefs.getString(key, null)
    override fun putStrings(values: Map<String, String?>) {
        // commit, not apply: the dashboard reads these keys from another component right after.
        prefs.edit(commit = true) {
            values.forEach { (k, v) -> if (v == null) remove(k) else putString(k, v) }
        }
    }
}

/**
 * Edits the screensaver's cards in the storage format the dashboard (HomePage) uses for the
 * standby dashboard ("standby_cards_prefs"), so the screensaver shows the change the next time
 * it starts. Mirrors the dashboard's own add and remove paths: the first card of an entity goes
 * in the entity lists, a second card of the same entity becomes an "entity#<id>" copy.
 */
class ScreensaverCardsStore(
    private val store: CardsKeyValueStore,
    private val clockConfig: () -> Map<String, Any> = { newClockCardConfig() },
) {

    enum class Orientation { PORTRAIT, LANDSCAPE, BOTH }

    data class Card(
        val itemId: String,
        val kind: String,
        val entityId: String,
        val name: String,
        val pageId: String,
        val portrait: Pair<Int, Int>?,
        val landscape: Pair<Int, Int>?,
    )

    fun list(liveNames: Map<String, String> = emptyMap()): List<Card> {
        val names = map(KEY_NAMES)
        val configs = configs()
        val pages = map(KEY_CARD_PAGE)
        val firstPage = pageIds().firstOrNull() ?: DEFAULT_PAGE
        val portrait = grid(KEY_GRID_PORTRAIT)
        val landscape = grid(KEY_GRID_LANDSCAPE)

        fun card(id: String, kind: String, entityId: String, fallbackName: String) = Card(
            itemId = id,
            kind = kind,
            entityId = entityId,
            name = names[id]?.takeIf { it.isNotBlank() } ?: fallbackName,
            pageId = pages[id] ?: firstPage,
            portrait = portrait[id],
            landscape = landscape[id],
        )

        val entityIds = (ids(KEY_SELECTED) + landscapeIds()).distinct()
        return buildList {
            entityIds.forEach { add(card(it, KIND_ENTITY, it, liveNames[it] ?: it)) }
            ids(KEY_INSTANCES).forEach {
                val target = it.substringBefore('#')
                add(card(it, KIND_COPY, target, liveNames[target] ?: target))
            }
            ids(KEY_BUTTONS).forEach {
                val label = (configs[it]?.get("label") as? JsonPrimitive)?.contentOrNull?.takeIf { l -> l.isNotBlank() }
                add(card(it, KIND_BUTTON, "", label ?: "Button"))
            }
            ids(KEY_CAMERAS).forEach {
                val camera = (configs[it]?.get("camera_name") as? JsonPrimitive)?.contentOrNull?.takeIf { l -> l.isNotBlank() }
                add(card(it, KIND_CAMERA, "", camera ?: "Camera"))
            }
            ids(KEY_CLOCKS).forEach { add(card(it, KIND_CLOCK, "", "Clock")) }
        }
    }

    /**
     * Adds a card for [entityId]. Returns the new card's item id: the entity id itself for its
     * first card, or a new "entity#<id>" copy when the screensaver already shows it.
     */
    fun addEntity(entityId: String): String {
        val portrait = ids(KEY_SELECTED)
        val landscape = landscapeIds()
        val id: String
        val updates = LinkedHashMap<String, String?>()
        if (entityId in portrait || entityId in landscape) {
            id = "$entityId#${UUID.randomUUID().toString().take(8)}"
            updates[KEY_INSTANCES] = (ids(KEY_INSTANCES) + id).joinToString(",")
            val configs = configs().toMutableMap()
            configs[id] = configs[entityId] ?: JsonObject(emptyMap())
            updates[KEY_CONFIGS] = JsonObject(configs).toString()
        } else {
            id = entityId
            updates[KEY_SELECTED] = (portrait + entityId).joinToString(",")
            updates[KEY_SELECTED_LAND] = (landscape + entityId).joinToString(",")
        }
        updates[KEY_CARD_PAGE] = withPage(id)
        store.putStrings(updates)
        return id
    }

    /** Adds a clock card with the dashboard's default clock options. Returns its item id. */
    fun addClock(): String {
        val id = "clock.card_${UUID.randomUUID().toString().replace("-", "")}"
        val configs = configs().toMutableMap()
        configs[id] = HaEntityMapper.toJson(clockConfig()) as JsonObject
        store.putStrings(
            mapOf(
                KEY_CLOCKS to (ids(KEY_CLOCKS) + id).joinToString(","),
                KEY_CONFIGS to JsonObject(configs).toString(),
                KEY_CARD_PAGE to withPage(id),
            )
        )
        return id
    }

    /** Removes the card [itemId]. Returns false when there is no such card. */
    fun remove(itemId: String): Boolean {
        val card = list().firstOrNull { it.itemId == itemId } ?: return false
        val updates = LinkedHashMap<String, String?>()
        val configs = configs().toMutableMap()
        val names = map(KEY_NAMES).toMutableMap()
        when (card.kind) {
            KIND_ENTITY -> {
                updates[KEY_SELECTED] = (ids(KEY_SELECTED) - itemId).joinToString(",")
                updates[KEY_SELECTED_LAND] = (landscapeIds() - itemId).joinToString(",")
            }
            else -> {
                val key = when (card.kind) {
                    KIND_COPY -> KEY_INSTANCES
                    KIND_BUTTON -> KEY_BUTTONS
                    KIND_CAMERA -> KEY_CAMERAS
                    else -> KEY_CLOCKS
                }
                updates[key] = (ids(key) - itemId).joinToString(",")
                configs.remove(itemId)
                names.remove(itemId)
                updates[KEY_CONFIGS] = JsonObject(configs).toString()
                updates[KEY_NAMES] = JsonObject(names.mapValues { JsonPrimitive(it.value) }).toString()
            }
        }
        updates[KEY_CARD_PAGE] = JsonObject(map(KEY_CARD_PAGE).minus(itemId).mapValues { JsonPrimitive(it.value) }).toString()
        listOf(KEY_GRID_PORTRAIT, KEY_GRID_LANDSCAPE).forEach { gridKey ->
            store.getString(gridKey)?.let { updates[gridKey] = gridWithout(gridKey, itemId) }
        }
        store.putStrings(updates)
        return true
    }

    /**
     * Moves the card [itemId] to the cell at [column], [row]. The dashboard pushes any card it
     * overlaps down and keeps the column within the grid. Returns false when there is no such card.
     */
    fun move(itemId: String, column: Int, row: Int, orientation: Orientation): Boolean {
        require(column >= 0 && row >= 0) { "column and row must be 0 or more." }
        if (list().none { it.itemId == itemId }) return false
        val keys = when (orientation) {
            Orientation.PORTRAIT -> listOf(KEY_GRID_PORTRAIT)
            Orientation.LANDSCAPE -> listOf(KEY_GRID_LANDSCAPE)
            Orientation.BOTH -> listOf(KEY_GRID_PORTRAIT, KEY_GRID_LANDSCAPE)
        }
        store.putStrings(keys.associateWith { key ->
            val obj = gridObject(key).toMutableMap()
            obj[GRID_PREFIX + itemId] = JsonPrimitive("$column,$row")
            JsonObject(obj).toString()
        })
        return true
    }

    // ── storage helpers ────────────────────────────────────────────────────

    private fun split(raw: String?): List<String> = raw?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

    private fun ids(key: String): List<String> = split(store.getString(key))

    /** An absent landscape list means "same as portrait", as the standby host reads it. */
    private fun landscapeIds(): List<String> =
        store.getString(KEY_SELECTED_LAND)?.let { split(it) } ?: ids(KEY_SELECTED)

    private fun parseObject(key: String): JsonObject =
        store.getString(key)?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() } ?: JsonObject(emptyMap())

    private fun map(key: String): Map<String, String> =
        parseObject(key).mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }.toMap()

    private fun configs(): Map<String, JsonObject> =
        parseObject(KEY_CONFIGS).mapNotNull { (k, v) -> (v as? JsonObject)?.let { k to it } }.toMap()

    private fun pageIds(): List<String> = store.getString(KEY_PAGES)?.let { raw ->
        runCatching {
            (Json.parseToJsonElement(raw) as JsonArray).mapNotNull {
                (it as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull?.takeIf { id -> id.isNotBlank() }
            }
        }.getOrNull()
    }.orEmpty()

    /** The card-to-page map with [id] on the active page, as the dashboard's picker does. */
    private fun withPage(id: String): String {
        val pages = pageIds()
        val active = store.getString(KEY_ACTIVE_PAGE)?.takeIf { it in pages } ?: pages.firstOrNull() ?: DEFAULT_PAGE
        val map = map(KEY_CARD_PAGE).toMutableMap()
        map[id] = active
        return JsonObject(map.mapValues { JsonPrimitive(it.value) }).toString()
    }

    private fun gridObject(key: String): JsonObject = parseObject(key)

    private fun grid(key: String): Map<String, Pair<Int, Int>> =
        gridObject(key).mapNotNull { (k, v) ->
            val parts = (v as? JsonPrimitive)?.contentOrNull?.split(',') ?: return@mapNotNull null
            val x = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: return@mapNotNull null
            val y = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: return@mapNotNull null
            k.removePrefix(GRID_PREFIX) to (x to y)
        }.toMap()

    private fun gridWithout(key: String, itemId: String): String =
        JsonObject(gridObject(key).minus(GRID_PREFIX + itemId)).toString()

    companion object {
        const val PREFS_NAME = "standby_cards_prefs"

        const val KIND_ENTITY = "entity"
        const val KIND_COPY = "entity_copy"
        const val KIND_CLOCK = "clock"
        const val KIND_BUTTON = "button"
        const val KIND_CAMERA = "camera"

        // Keys and formats shared with HomePage / HomeStandbyHost.
        const val KEY_SELECTED = "selected_entities"
        const val KEY_SELECTED_LAND = "selected_entities_land"
        const val KEY_INSTANCES = "entity_instance_ids_v1"
        const val KEY_BUTTONS = "button_card_ids_v2"
        const val KEY_CAMERAS = "camera_card_ids_v2"
        const val KEY_CLOCKS = "clock_card_ids_v1"
        const val KEY_CONFIGS = "card_cfg_v2"
        const val KEY_NAMES = "entity_names"
        const val KEY_PAGES = "pages_v1"
        const val KEY_CARD_PAGE = "card_page_v1"
        const val KEY_ACTIVE_PAGE = "active_page_v1"
        const val KEY_GRID_PORTRAIT = "dashboard_grid_v1"
        const val KEY_GRID_LANDSCAPE = "dashboard_grid_land_v1"
        const val GRID_PREFIX = "ent:"
        const val DEFAULT_PAGE = "home"
    }
}
