package com.feldman.ha.appfunctions

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.appfunctions.AppFunctionContext
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.appfunctions.service.AppFunction
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import com.feldman.ha.widgets.CachedPreferencesGlanceStateDefinition
import com.feldman.ha.widgets.CardStyle
import com.feldman.ha.widgets.CardWidgetPinner
import com.feldman.ha.widgets.FACT_ENTITY_ID
import com.feldman.ha.widgets.FACT_FRIENDLY_NAME
import com.feldman.ha.widgets.FACT_LAST_INTERACTION
import com.feldman.ha.widgets.FACT_REMOVED_ROWS
import com.feldman.ha.widgets.FACT_REQUIRE_AUTH
import com.feldman.ha.widgets.FACT_ROW_ORDER
import com.feldman.ha.widgets.FACT_STATE
import com.feldman.ha.widgets.FACT_STATE_TEMPLATE
import com.feldman.ha.widgets.FACT_THEME
import com.feldman.ha.widgets.FactoryGlanceAppWidget
import com.feldman.ha.widgets.RowVisibility
import com.feldman.ha.widgets.WidgetRefreshScheduler
import com.feldman.ha.widgets.WidgetRegistry
import com.feldman.ha.widgets.WidgetSpec
import com.feldman.ha.widgets.generated.FactoryWidgetProviderCatalog
import com.feldman.ha.widgets.mapHAEntityToPreferences
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Feldman Home's home-screen widgets: list them, reconfigure them, ask to pin a new one. */
class WidgetFunctions(
    private val context: Context,
    private val gateway: HomeAssistantGateway,
) {

    private data class Placed(val appWidgetId: Int, val type: String, val spec: WidgetSpec)

    private fun placed(): List<Placed> {
        WidgetRegistry.init(context)
        val manager = AppWidgetManager.getInstance(context)
        return FactoryWidgetProviderCatalog.entries.flatMap { entry ->
            val spec = WidgetRegistry.spec(entry.widgetKey) ?: return@flatMap emptyList()
            manager.getAppWidgetIds(ComponentName(context.packageName, entry.receiverClassName))
                .map { Placed(it, entry.widgetKey, spec) }
        }.sortedBy { it.appWidgetId }
    }

    /**
     * Lists the Feldman Home widgets on the home screen with their configuration.
     *
     * @param appFunctionContext The context in which the AppFunction is executed.
     * @return Every placed widget; empty when there are none.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun listWidgets(appFunctionContext: AppFunctionContext): List<WidgetInfo> =
        placed().mapNotNull { widget ->
            val glanceId = glanceId(widget.appWidgetId) ?: return@mapNotNull null
            info(widget, state(glanceId))
        }

    /**
     * Changes a placed widget's configuration, as its configure screen does, and redraws it.
     * Omitted options keep their current value.
     *
     * @param appFunctionContext The context in which the AppFunction is executed.
     * @param appWidgetId The widget's id, from listWidgets.
     * @param entityId The entity to show, of the widget type's domain (a light widget takes a `light.` entity).
     * @param name The name the widget shows; empty restores the entity's own name.
     * @param theme auto, light or dark.
     * @param requireAuth Whether a tap asks for the device credential before acting.
     * @param stateTemplate A template for the state text, for example `{{ states('sensor.x') }} °C`; empty for the plain state.
     * @param rowOrder The rows in display order, from listWidgets' availableRows.
     * @param hiddenRows The rows to hide, from availableRows; empty shows every row.
     * @param enabledToggles The options to turn on, from availableToggles; every other option is turned off.
     * @return The widget's configuration afterwards.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun configureWidget(
        appFunctionContext: AppFunctionContext,
        appWidgetId: Int,
        entityId: String? = null,
        name: String? = null,
        theme: String? = null,
        requireAuth: Boolean? = null,
        stateTemplate: String? = null,
        rowOrder: List<String>? = null,
        hiddenRows: List<String>? = null,
        enabledToggles: List<String>? = null,
    ): WidgetInfo {
        val widgets = placed()
        val widget = widgets.firstOrNull { it.appWidgetId == appWidgetId }
            ?: throw AppFunctionElementNotFoundException(
                "No Feldman Home widget $appWidgetId. Widgets: ${widgets.joinToString { "${it.appWidgetId} (${it.type})" }.ifEmpty { "none" }}."
            )
        val spec = widget.spec
        val glanceId = glanceId(appWidgetId)
            ?: throw AppFunctionElementNotFoundException("Widget $appWidgetId is not bound yet; try again shortly.")

        val newTheme = theme?.trim()?.lowercase()?.also {
            if (it !in THEMES) throw AppFunctionInvalidArgumentException("theme must be one of ${THEMES.joinToString(", ")}.")
        }
        val rows = availableRows(spec)
        rowOrder?.let { requireSubset("rowOrder", it, rows) }
        hiddenRows?.let { requireSubset("hiddenRows", it, rows) }
        val toggles = spec.toggles.map { it.id }
        enabledToggles?.let { requireSubset("enabledToggles", it, toggles) }

        val newEntity = entityId?.trim()?.let { id ->
            if (spec.style == CardStyle.CLOCK) throw AppFunctionInvalidArgumentException("A ${widget.type} widget shows no entity.")
            if (!HaEntityMapper.isEntityId(id)) throw AppFunctionInvalidArgumentException("`$id` is not an entity id.")
            val prefix = spec.configureQuery.entityPrefix.ifBlank {
                if (spec.style == CardStyle.BUTTON) "" else "${spec.domain}."
            }
            if (prefix.isNotEmpty() && !id.startsWith(prefix)) {
                throw AppFunctionInvalidArgumentException("A ${widget.type} widget takes a `$prefix` entity, not $id.")
            }
            gateway.state(id)
        }

        val newName: String? = when {
            name != null && name.isNotBlank() -> name.trim()
            name != null -> (newEntity ?: state(glanceId)[FACT_ENTITY_ID]?.let { gateway.state(it) })
                ?.let { HaEntityMapper.friendlyName(it) } ?: spec.title
            newEntity != null -> HaEntityMapper.friendlyName(newEntity)
            else -> null
        }

        withContext(NonCancellable) {
            updateAppWidgetState(context, CachedPreferencesGlanceStateDefinition, glanceId) { prefs ->
                prefs.toMutablePreferences().apply {
                    if (newEntity != null) {
                        this[FACT_ENTITY_ID] = newEntity.entity_id
                        this[FACT_STATE] = newEntity.state
                        mapHAEntityToPreferences(newEntity, spec, this)
                    }
                    if (newName != null) this[FACT_FRIENDLY_NAME] = newName
                    if (newTheme != null) this[FACT_THEME] = newTheme
                    if (requireAuth != null) this[FACT_REQUIRE_AUTH] = requireAuth
                    if (stateTemplate != null) this[FACT_STATE_TEMPLATE] = stateTemplate.trim()
                    if (rowOrder != null) this[FACT_ROW_ORDER] = rowOrder.joinToString("|")
                    if (hiddenRows != null) this[FACT_REMOVED_ROWS] = hiddenRows.joinToString("|")
                    if (enabledToggles != null) {
                        toggles.forEach { id -> this[booleanPreferencesKey("fact_toggle_$id")] = id in enabledToggles }
                    }
                    this[FACT_LAST_INTERACTION] = System.currentTimeMillis()
                    val count = intPreferencesKey("fact_update_count")
                    this[count] = (this[count] ?: 0) + 1
                }
            }
            // The configure screen's refresh sequence.
            FactoryGlanceAppWidget(widget.type).update(context, glanceId)
            WidgetRefreshScheduler.requestProviderUpdate(context, widget.type, appWidgetId)
            WidgetRefreshScheduler.requestImmediate(context, widget.type, refreshFromApi = true)
            if (newEntity != null) WidgetRefreshScheduler.reloadWebSocket(context)
        }
        return info(widget, state(glanceId))
    }

    /**
     * Asks the launcher to pin a new widget for an entity. The launcher shows the user a
     * confirmation; nothing is added until they accept. Works only while Feldman Home is in the
     * foreground on most launchers.
     *
     * @param appFunctionContext The context in which the AppFunction is executed.
     * @param entityId The entity the widget shows, from listEntities.
     * @return Whether the request reached the launcher.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun requestPinWidget(appFunctionContext: AppFunctionContext, entityId: String): PinWidgetResult {
        val id = entityId.trim()
        if (!HaEntityMapper.isEntityId(id)) throw AppFunctionInvalidArgumentException("`$entityId` is not an entity id.")
        if (!AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported) {
            return PinWidgetResult(id, "launcher_unsupported", "The current launcher does not support pinning widgets.")
        }
        if (!CardWidgetPinner.canPin(context, id)) {
            val types = FactoryWidgetProviderCatalog.entries.joinToString(", ") { it.widgetKey }
            return PinWidgetResult(id, "unsupported_entity", "No Feldman Home widget type for ${HaEntityMapper.domainOf(id)}. Types: $types.")
        }
        val requested = CardWidgetPinner.requestPin(context, id)
        return if (requested) {
            PinWidgetResult(id, "requested", "The launcher is asking the user to place the widget.")
        } else {
            PinWidgetResult(id, "launcher_unsupported", "The launcher refused the request; open Feldman Home and try again.")
        }
    }

    private suspend fun glanceId(appWidgetId: Int): GlanceId? =
        runCatching { GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId) }.getOrNull()

    private suspend fun state(glanceId: GlanceId): Preferences =
        getAppWidgetState(context, CachedPreferencesGlanceStateDefinition, glanceId)

    private fun availableRows(spec: WidgetSpec): List<String> =
        spec.rows.filter { it.visibility != RowVisibility.APP }.map { it.id }

    private fun requireSubset(param: String, values: List<String>, allowed: List<String>) {
        val unknown = values.filter { it !in allowed }
        if (unknown.isNotEmpty()) {
            throw AppFunctionInvalidArgumentException(
                "$param has unknown ${unknown.joinToString(", ")}; allowed: ${allowed.joinToString(", ").ifEmpty { "none" }}."
            )
        }
    }

    private fun info(widget: Placed, prefs: Preferences): WidgetInfo {
        val spec = widget.spec
        val split = { raw: String? -> raw?.split('|')?.filter { it.isNotBlank() }.orEmpty() }
        val rows = availableRows(spec)
        val order = split(prefs[FACT_ROW_ORDER]).ifEmpty { rows }
        return WidgetInfo(
            appWidgetId = widget.appWidgetId,
            type = widget.type,
            typeTitle = spec.title,
            entityId = prefs[FACT_ENTITY_ID].orEmpty(),
            name = prefs[FACT_FRIENDLY_NAME] ?: spec.title,
            theme = prefs[FACT_THEME] ?: "auto",
            requireAuth = prefs[FACT_REQUIRE_AUTH] ?: false,
            stateTemplate = prefs[FACT_STATE_TEMPLATE].orEmpty(),
            rowOrder = order,
            hiddenRows = split(prefs[FACT_REMOVED_ROWS]),
            availableRows = rows,
            enabledToggles = spec.toggles.filter { prefs[booleanPreferencesKey("fact_toggle_${it.id}")] ?: it.defaultValue }.map { it.id },
            availableToggles = spec.toggles.map { it.id },
        )
    }

    private companion object {
        val THEMES = listOf("auto", "light", "dark")
    }
}
