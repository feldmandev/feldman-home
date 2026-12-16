package com.feldman.ha.appfunctions

import androidx.appfunctions.AppFunctionSerializable

/** One setting an agent may read or change. Values are encoded as App Control's table says. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class SettingInfo(
    /** Stable, dot-separated key, for example `screensaver.orientation`. */
    val key: String,
    /** The label the app's settings screen shows. */
    val title: String,
    /** One line; empty if the title says it all. */
    val description: String,
    /** boolean, int, float, string, enum, color, time or duration. */
    val type: String,
    /** The allowed values of an enum; empty otherwise. */
    val options: List<String>,
    /** Lower numeric bound; empty when unbounded. */
    val min: String,
    /** Upper numeric bound; empty when unbounded. */
    val max: String,
    /** The current value, encoded as for setSetting. */
    val value: String,
)

/** A setting's key and its current value. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class SettingValue(
    /** The setting key. */
    val key: String,
    /** The value, encoded as describeSettings' type says. */
    val value: String,
)

/** A name and value pair. Structured values (lists, objects) are JSON. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class EntityAttribute(
    /** Attribute name, as Home Assistant reports it. */
    val name: String,
    /** Attribute value; lists and objects as JSON. */
    val value: String,
)

/** A Home Assistant entity. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class EntityInfo(
    /** The entity id, for example `light.kitchen`. */
    val entityId: String,
    /** The friendly name, or the entity id when it has none. */
    val name: String,
    /** The current state, for example `on`, `off`, `21.5`. */
    val state: String,
    /** The domain, the part of the id before the dot. */
    val domain: String,
    /** The area id, or empty when the entity has no area or areas are unavailable. */
    val areaId: String,
    /** The area name, or empty. */
    val areaName: String,
    /** Key attributes (listEntities) or every attribute (getEntity). */
    val attributes: List<EntityAttribute>,
)

/** The entities that matched a listEntities query. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class EntityListResult(
    /** How many entities matched before the limit was applied. */
    val totalMatches: Int,
    /** The matching entities, sorted by entity id, at most `limit` of them. */
    val entities: List<EntityInfo>,
)

/** A Home Assistant area. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class AreaInfo(
    /** The area id, for use as listEntities' area filter. */
    val areaId: String,
    /** The area name. */
    val name: String,
    /** How many entities are in the area, directly or through their device. */
    val entityCount: Int,
)

/** What a service call did. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class ServiceCallResult(
    /** The service domain that was called. */
    val domain: String,
    /** The service that was called. */
    val service: String,
    /** The entities the call targeted; empty when it targeted none. */
    val entityIds: List<String>,
    /** A one-line summary of what happened. */
    val message: String,
    /** The targeted entities' states after the call, where they could be read. */
    val states: List<EntityInfo>,
)

/** A card on the screensaver (the standby dashboard). */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class ScreensaverItem(
    /** The id to pass to removeScreensaverItem and moveScreensaverItem. */
    val itemId: String,
    /** entity, entity_copy, clock, button or camera. */
    val kind: String,
    /** The Home Assistant entity the card shows; empty for clock, button and camera cards. */
    val entityId: String,
    /** The card's name. */
    val name: String,
    /** The dashboard page the card is on. */
    val pageId: String,
    /** The saved portrait cell's column, or -1 when the card is placed automatically. */
    val portraitColumn: Int,
    /** The saved portrait cell's row, or -1. */
    val portraitRow: Int,
    /** The saved landscape cell's column, or -1. */
    val landscapeColumn: Int,
    /** The saved landscape cell's row, or -1. */
    val landscapeRow: Int,
)

/** A Feldman Home widget on the home screen. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class WidgetInfo(
    /** The widget's id, for configureWidget. */
    val appWidgetId: Int,
    /** The widget type, for example `light` or `climate`. */
    val type: String,
    /** The widget type's name, for example `Light`. */
    val typeTitle: String,
    /** The entity the widget controls; empty until it is configured. */
    val entityId: String,
    /** The name the widget shows. */
    val name: String,
    /** auto, light or dark. */
    val theme: String,
    /** Whether a tap asks for the device credential before acting. */
    val requireAuth: Boolean,
    /** The state-text template; empty for the plain state. */
    val stateTemplate: String,
    /** Rows of this type, in the order the widget shows them. */
    val rowOrder: List<String>,
    /** Rows that are hidden. */
    val hiddenRows: List<String>,
    /** Every row this widget type can show. */
    val availableRows: List<String>,
    /** Options (toggles) of this widget type that are on. */
    val enabledToggles: List<String>,
    /** Every option (toggle) this widget type has. */
    val availableToggles: List<String>,
)

/** The outcome of a pin request. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class PinWidgetResult(
    /** The entity the widget would show. */
    val entityId: String,
    /** requested (the launcher is asking the user), unsupported_entity or launcher_unsupported. */
    val status: String,
    /** A one-line explanation. */
    val message: String,
)
