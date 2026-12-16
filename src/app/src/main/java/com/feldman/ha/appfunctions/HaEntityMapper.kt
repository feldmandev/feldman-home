package com.feldman.ha.appfunctions

import com.feldman.ha.data.HAEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** An area and the entities in it, as Home Assistant's template engine reports them. */
data class HaArea(val id: String, val name: String, val entityIds: List<String>)

/**
 * Pure translation between Home Assistant's REST shapes and App Control's result types.
 * Kept free of Android so it runs in plain unit tests.
 */
object HaEntityMapper {

    private val ENTITY_ID = Regex("^[a-z0-9_]+\\.[a-z0-9_]+$")
    private val NAME = Regex("^[a-z0-9_]+$")

    /**
     * Attributes that can carry credentials. `entity_picture` on cameras and media players is a
     * proxy URL with an access token in its query string.
     */
    private val SECRET_ATTRIBUTES = setOf("access_token", "entity_picture", "token")

    /** The attributes listEntities includes: enough to act on an entity without a getEntity. */
    val KEY_ATTRIBUTES: List<String> = listOf(
        "device_class", "unit_of_measurement",
        "brightness", "color_mode", "supported_color_modes", "color_temp_kelvin", "rgb_color",
        "current_temperature", "temperature", "target_temp_low", "target_temp_high",
        "hvac_action", "hvac_modes", "fan_mode", "preset_mode",
        "current_position", "percentage",
        "volume_level", "is_volume_muted", "media_title", "source",
        "battery_level", "code_format",
    )

    /**
     * Home Assistant template that lists every area with its entities as JSON. `area_entities`
     * includes entities that only belong to an area through their device.
     */
    const val AREAS_TEMPLATE: String =
        "{% set ns = namespace(out=[]) %}" +
            "{% for a in areas() %}" +
            "{% set ns.out = ns.out + [{'id': a, 'name': area_name(a), 'entities': area_entities(a)}] %}" +
            "{% endfor %}" +
            "{{ ns.out | tojson }}"

    fun isEntityId(value: String): Boolean = ENTITY_ID.matches(value)

    fun isServiceName(value: String): Boolean = NAME.matches(value)

    fun domainOf(entityId: String): String = entityId.substringBefore('.')

    fun friendlyName(entity: HAEntity): String =
        (entity.attributes["friendly_name"] as? String)?.takeIf { it.isNotBlank() } ?: entity.entity_id

    /** [entity] as an [EntityInfo]; [allAttributes] selects every attribute instead of the key ones. */
    fun toEntityInfo(entity: HAEntity, area: HaArea?, allAttributes: Boolean): EntityInfo {
        val attributes = entity.attributes
            .filterKeys { it !in SECRET_ATTRIBUTES && it != "friendly_name" }
            .let { attrs ->
                if (allAttributes) attrs.toSortedMap().entries.map { it.key to it.value }
                else KEY_ATTRIBUTES.mapNotNull { name -> attrs[name]?.let { name to it } }
            }
            .map { (name, value) -> EntityAttribute(name, encodeValue(value)) }
        return EntityInfo(
            entityId = entity.entity_id,
            name = friendlyName(entity),
            state = entity.state,
            domain = domainOf(entity.entity_id),
            areaId = area?.id.orEmpty(),
            areaName = area?.name.orEmpty(),
            attributes = attributes,
        )
    }

    /** Maps each entity id to its area. */
    fun areaIndex(areas: List<HaArea>): Map<String, HaArea> = buildMap {
        areas.forEach { area -> area.entityIds.forEach { putIfAbsent(it, area) } }
    }

    /**
     * Whether [entity] passes listEntities' filters. Blank filters match everything. [area]
     * matches an area id or name; [search] matches the id or friendly name, ignoring case.
     */
    fun matches(entity: HAEntity, entityArea: HaArea?, domain: String?, area: String?, search: String?): Boolean {
        if (!domain.isNullOrBlank() && domainOf(entity.entity_id) != domain.trim().lowercase()) return false
        if (!area.isNullOrBlank()) {
            val wanted = area.trim()
            if (entityArea == null) return false
            if (!entityArea.id.equals(wanted, ignoreCase = true) && !entityArea.name.equals(wanted, ignoreCase = true)) {
                return false
            }
        }
        if (!search.isNullOrBlank()) {
            val needle = search.trim()
            if (!entity.entity_id.contains(needle, ignoreCase = true) &&
                !friendlyName(entity).contains(needle, ignoreCase = true)
            ) return false
        }
        return true
    }

    /** Encodes an attribute value: scalars as text (whole numbers without `.0`), the rest as JSON. */
    fun encodeValue(value: Any?): String = when (value) {
        null -> ""
        is String -> value
        is Boolean -> value.toString()
        is Number -> formatNumber(value)
        else -> toJson(value).toString()
    }

    private fun formatNumber(value: Number): String {
        val d = value.toDouble()
        return if (value is Double || value is Float) {
            if (d == Math.floor(d) && !d.isInfinite() && kotlin.math.abs(d) < 1e15) d.toLong().toString() else d.toString()
        } else value.toString()
    }

    fun toJson(value: Any?): JsonElement = when (value) {
        null -> JsonNull
        is JsonElement -> value
        is String -> JsonPrimitive(value)
        is Boolean -> JsonPrimitive(value)
        is Number -> {
            val d = value.toDouble()
            if ((value is Double || value is Float) && d == Math.floor(d) && !d.isInfinite() && kotlin.math.abs(d) < 1e15) {
                JsonPrimitive(d.toLong())
            } else JsonPrimitive(value)
        }
        is Map<*, *> -> JsonObject(value.entries.associate { (k, v) -> k.toString() to toJson(v) })
        is Iterable<*> -> JsonArray(value.map { toJson(it) })
        is Array<*> -> JsonArray(value.map { toJson(it) })
        else -> JsonPrimitive(value.toString())
    }

    /**
     * Parses callService's `data` (a JSON object) into the body map Retrofit sends. Blank means
     * no data. Throws [IllegalArgumentException] when it is not a JSON object.
     */
    fun parseServiceData(json: String?): Map<String, Any> {
        if (json.isNullOrBlank()) return emptyMap()
        val element = try {
            Json.parseToJsonElement(json)
        } catch (e: Exception) {
            throw IllegalArgumentException("data is not valid JSON: ${e.message?.take(120)}")
        }
        if (element !is JsonObject) throw IllegalArgumentException("data must be a JSON object, for example {\"brightness_pct\": 40}")
        @Suppress("UNCHECKED_CAST")
        return fromJson(element) as Map<String, Any>
    }

    /** Turns JSON into plain Kotlin values: maps, lists, String, Boolean, Long or Double. */
    fun fromJson(element: JsonElement): Any? = when (element) {
        is JsonNull -> null
        is JsonObject -> element.entries.mapNotNull { (k, v) -> fromJson(v)?.let { k to it } }.toMap()
        is JsonArray -> element.mapNotNull { fromJson(it) }
        is JsonPrimitive -> when {
            element.isString -> element.content
            element.booleanOrNull != null -> element.booleanOrNull
            element.longOrNull != null -> element.longOrNull
            else -> element.doubleOrNull ?: element.contentOrNull
        }
    }

    /**
     * Builds a service-call body: [data] plus the target entities. One id is sent as a string,
     * several as a list, as Home Assistant accepts both. An `entity_id` inside [data] is replaced.
     */
    fun serviceBody(entityIds: List<String>, data: Map<String, Any>): Map<String, Any> {
        val body = LinkedHashMap(data)
        when (entityIds.size) {
            0 -> Unit
            1 -> body["entity_id"] = entityIds.single()
            else -> body["entity_id"] = entityIds
        }
        return body
    }

    /** Entity ids from callService's parameters, trimmed and de-duplicated. */
    fun normalizeEntityIds(entityIds: List<String>?): List<String> =
        entityIds.orEmpty().flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    /** Parses the output of [AREAS_TEMPLATE]. Unparseable output gives no areas. */
    fun parseAreas(text: String): List<HaArea> = runCatching {
        Json.parseToJsonElement(text.trim()).jsonArray.mapNotNull { item ->
            val obj = item.jsonObject
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            HaArea(
                id = id,
                name = obj["name"]?.jsonPrimitive?.contentOrNull ?: id,
                entityIds = (obj["entities"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
            )
        }
    }.getOrDefault(emptyList())

    /**
     * The service that toggles [entity], or performs its single action for domains without
     * on/off. A lock has no toggle service, so its current state picks lock or unlock.
     */
    fun toggleService(entity: HAEntity): Pair<String, String> = when (val domain = domainOf(entity.entity_id)) {
        "lock" -> "lock" to if (entity.state == "locked") "unlock" else "lock"
        "cover" -> "cover" to "toggle"
        "automation" -> "automation" to "toggle"
        "script" -> "script" to "turn_on"
        "scene" -> "scene" to "turn_on"
        "button", "input_button" -> domain to "press"
        "light", "switch", "fan", "input_boolean", "media_player", "humidifier",
        "siren", "remote", "valve" -> domain to "toggle"
        else -> "homeassistant" to "toggle"
    }

    /** Domains whose actions are physical-security sensitive. */
    val SENSITIVE_DOMAINS: Set<String> = setOf("lock", "alarm_control_panel", "cover")
}
