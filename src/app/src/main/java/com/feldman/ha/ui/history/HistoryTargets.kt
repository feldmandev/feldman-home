package com.feldman.ha.ui.history

import com.feldman.ha.api.HomeAssistantApi
import com.feldman.ha.data.HAEntity
import org.json.JSONArray

enum class HistoryTargetType(val label: String, val icon: String) {
    ENTITY("Entity", "adjust"),
    DEVICE("Device", "devices"),
    AREA("Area", "room"),
    LABEL("Label", "label")
}

data class HistoryTarget(
    val type: HistoryTargetType,
    val id: String,
    val name: String
)

data class HistoryTargetCatalog(
    val devices: List<HistoryTarget> = emptyList(),
    val areas: List<HistoryTarget> = emptyList(),
    val labels: List<HistoryTarget> = emptyList()
)

suspend fun loadHistoryTargetCatalog(api: HomeAssistantApi): HistoryTargetCatalog {
    suspend fun load(type: HistoryTargetType, template: String): List<HistoryTarget> = runCatching {
        val values = JSONArray(api.renderTemplate(mapOf("template" to template.trimIndent())).string())
        buildList {
            repeat(values.length()) { index ->
                val item = values.optJSONObject(index) ?: return@repeat
                val id = item.optString("id").takeIf(String::isNotBlank) ?: return@repeat
                add(HistoryTarget(type, id, item.optString("name").ifBlank { id }))
            }
        }.sortedBy { it.name.lowercase() }
    }.getOrDefault(emptyList())
    return HistoryTargetCatalog(
        devices = load(
            HistoryTargetType.DEVICE,
            """
                {% set ns = namespace(items=[], ids=[]) %}
                {% for state in states %}
                  {% set id = device_id(state.entity_id) %}
                  {% if id and id not in ns.ids %}
                    {% set ns.ids = ns.ids + [id] %}
                    {% set ns.items = ns.items + [{'id': id, 'name': device_attr(id, 'name_by_user') or device_attr(id, 'name') or id}] %}
                  {% endif %}
                {% endfor %}
                {{ ns.items | to_json }}
            """
        ),
        areas = load(
            HistoryTargetType.AREA,
            """
                {% set ns = namespace(items=[]) %}
                {% for id in areas() %}
                  {% set ns.items = ns.items + [{'id': id, 'name': area_name(id) or id}] %}
                {% endfor %}
                {{ ns.items | to_json }}
            """
        ),
        labels = load(
            HistoryTargetType.LABEL,
            """
                {% set ns = namespace(items=[]) %}
                {% for id in labels() %}
                  {% set ns.items = ns.items + [{'id': id, 'name': label_name(id) or id}] %}
                {% endfor %}
                {{ ns.items | to_json }}
            """
        )
    )
}

suspend fun resolveHistoryTargets(
    api: HomeAssistantApi,
    targets: List<HistoryTarget>,
    allEntities: List<HAEntity>
): List<String> {
    val available = allEntities.mapTo(mutableSetOf()) { it.entity_id }
    val direct = targets.filter { it.type == HistoryTargetType.ENTITY }.map { it.id }
    val devices = targets.filter { it.type == HistoryTargetType.DEVICE }.map { it.id }
    val areas = targets.filter { it.type == HistoryTargetType.AREA }.map { it.id }
    val labels = targets.filter { it.type == HistoryTargetType.LABEL }.map { it.id }
    if (devices.isEmpty() && areas.isEmpty() && labels.isEmpty()) {
        return direct.distinct().filter { it in available }
    }

    suspend fun resolve(template: String): List<String> = runCatching {
        val values = JSONArray(api.renderTemplate(mapOf("template" to template.trimIndent())).string())
        buildList {
            repeat(values.length()) { index -> values.optString(index).takeIf(String::isNotBlank)?.let(::add) }
        }
    }.getOrDefault(emptyList())
    fun json(values: List<String>): String = JSONArray(values).toString()
    val ids = buildList {
        addAll(direct)
        addAll(resolve("""
            {% set ns = namespace(ids=[]) %}
            {% for id in ${json(devices)} %}{% set ns.ids = ns.ids + device_entities(id) %}{% endfor %}
            {{ ns.ids | unique | list | to_json }}
        """))
        addAll(resolve("""
            {% set ns = namespace(ids=[]) %}
            {% for id in ${json(areas)} %}{% set ns.ids = ns.ids + area_entities(id) %}{% endfor %}
            {{ ns.ids | unique | list | to_json }}
        """))
        addAll(resolve("""
            {% set ns = namespace(ids=[]) %}
            {% for id in ${json(labels)} %}
              {% set ns.ids = ns.ids + label_entities(id) %}
              {% for device in label_devices(id) %}{% set ns.ids = ns.ids + device_entities(device) %}{% endfor %}
              {% for area in label_areas(id) %}{% set ns.ids = ns.ids + area_entities(area) %}{% endfor %}
            {% endfor %}
            {{ ns.ids | unique | list | to_json }}
        """))
    }
    return ids.distinct().filter { it in available }
}
