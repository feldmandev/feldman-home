package com.feldman.ha.appfunctions

import androidx.appfunctions.AppFunctionContext
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.appfunctions.service.AppFunction
import kotlinx.coroutines.CancellationException

/**
 * Home Assistant actions over the app's own signed-in connection. Every call goes to the server
 * the user connected in Feldman Home; the server address and token never appear in results.
 */
class HomeAssistantFunctions(private val gateway: HomeAssistantGateway) {

    /**
     * Lists Home Assistant entities with their state, area and key attributes, sorted by entity id.
     *
     * @param appFunctionContext The context in which the AppFunction is executed.
     * @param domain Only entities of this domain, for example `light`; omit for all.
     * @param area Only entities in this area, by area id or name (see listAreas); omit for all.
     * @param search Only entities whose id or name contains this text, ignoring case; omit for all.
     * @param limit The most entities to return, 1 to 1000; omit for 200.
     * @return The number of matches and the first `limit` of them.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun listEntities(
        appFunctionContext: AppFunctionContext,
        domain: String? = null,
        area: String? = null,
        search: String? = null,
        limit: Int? = null,
    ): EntityListResult {
        val max = when {
            limit == null || limit == 0 -> 200
            limit in 1..1000 -> limit
            else -> throw AppFunctionInvalidArgumentException("limit must be 1 to 1000, or 0 for 200.")
        }
        val states = gateway.states()
        val areaIndex = HaEntityMapper.areaIndex(gateway.areas())
        val matches = states
            .filter { HaEntityMapper.matches(it, areaIndex[it.entity_id], domain, area, search) }
            .sortedBy { it.entity_id }
        return EntityListResult(
            totalMatches = matches.size,
            entities = matches.take(max).map { HaEntityMapper.toEntityInfo(it, areaIndex[it.entity_id], allAttributes = false) },
        )
    }

    /**
     * Reads one entity with its state, area and every attribute.
     *
     * @param appFunctionContext The context in which the AppFunction is executed.
     * @param entityId The entity id, for example `light.kitchen`, from listEntities.
     * @return The entity.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun getEntity(appFunctionContext: AppFunctionContext, entityId: String): EntityInfo {
        val id = requireEntityId(entityId)
        val entity = gateway.state(id)
        val area = HaEntityMapper.areaIndex(gateway.areas())[id]
        return HaEntityMapper.toEntityInfo(entity, area, allAttributes = true)
    }

    /**
     * Lists the Home Assistant areas, for listEntities' area filter.
     *
     * @param appFunctionContext The context in which the AppFunction is executed.
     * @return Every area with its entity count; empty if the server does not report areas.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun listAreas(appFunctionContext: AppFunctionContext): List<AreaInfo> =
        gateway.areas()
            .sortedBy { it.name.lowercase() }
            .map { AreaInfo(areaId = it.id, name = it.name, entityCount = it.entityIds.size) }

    /**
     * Calls a Home Assistant service, for example `light.turn_on`. This acts on real devices.
     * Sensitive domains act on physical security: `lock` (unlock a door), `alarm_control_panel`
     * (disarm an alarm) and `cover` (open a garage door or gate); call them only when the user
     * asked for exactly that.
     *
     * @param appFunctionContext The context in which the AppFunction is executed.
     * @param domain The service domain, for example `light`, `climate` or `homeassistant`.
     * @param service The service, for example `turn_on` or `set_temperature`.
     * @param entityIds The target entity ids; omit for a service that takes no target.
     * @param data Extra service data as a JSON object, for example `{"brightness_pct": 40}`; omit for none.
     * @return What was called and the targets' states afterwards.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun callService(
        appFunctionContext: AppFunctionContext,
        domain: String,
        service: String,
        entityIds: List<String>? = null,
        data: String? = null,
    ): ServiceCallResult {
        val d = domain.trim().lowercase()
        val s = service.trim().lowercase()
        if (!HaEntityMapper.isServiceName(d)) throw AppFunctionInvalidArgumentException("domain must look like `light`.")
        if (!HaEntityMapper.isServiceName(s)) throw AppFunctionInvalidArgumentException("service must look like `turn_on`.")
        val ids = HaEntityMapper.normalizeEntityIds(entityIds)
        ids.forEach { requireEntityId(it) }
        val payload = try {
            HaEntityMapper.parseServiceData(data)
        } catch (e: IllegalArgumentException) {
            throw AppFunctionInvalidArgumentException(e.message ?: "data is not a JSON object.")
        }
        return perform(d, s, ids, payload)
    }

    /**
     * Toggles an entity on or off. For entities without on/off it performs their one action:
     * presses a button, runs a script, activates a scene; a lock is locked or unlocked and a
     * cover opened or closed, which act on physical security.
     *
     * @param appFunctionContext The context in which the AppFunction is executed.
     * @param entityId The entity id, from listEntities.
     * @return The service that was called and the entity's state afterwards.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun toggleEntity(appFunctionContext: AppFunctionContext, entityId: String): ServiceCallResult {
        val id = requireEntityId(entityId)
        val entity = gateway.state(id)
        val (domain, service) = HaEntityMapper.toggleService(entity)
        return perform(domain, service, listOf(id), emptyMap())
    }

    /**
     * Sets a light's brightness. 0 turns the light off.
     *
     * @param appFunctionContext The context in which the AppFunction is executed.
     * @param entityId A `light.` entity id.
     * @param percent Brightness from 0 to 100.
     * @return The light's state afterwards.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun setLightBrightness(
        appFunctionContext: AppFunctionContext,
        entityId: String,
        percent: Int,
    ): ServiceCallResult {
        val id = requireEntityId(entityId)
        if (HaEntityMapper.domainOf(id) != "light") throw AppFunctionInvalidArgumentException("$id is not a light.")
        if (percent !in 0..100) throw AppFunctionInvalidArgumentException("percent must be 0 to 100.")
        return if (percent == 0) perform("light", "turn_off", listOf(id), emptyMap())
        else perform("light", "turn_on", listOf(id), mapOf("brightness_pct" to percent))
    }

    /**
     * Activates a Home Assistant scene.
     *
     * @param appFunctionContext The context in which the AppFunction is executed.
     * @param sceneId A `scene.` entity id, from listEntities with domain `scene`.
     * @return What was called.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun activateScene(appFunctionContext: AppFunctionContext, sceneId: String): ServiceCallResult {
        val id = requireEntityId(sceneId)
        if (HaEntityMapper.domainOf(id) != "scene") throw AppFunctionInvalidArgumentException("$id is not a scene.")
        return perform("scene", "turn_on", listOf(id), emptyMap())
    }

    private suspend fun perform(
        domain: String,
        service: String,
        ids: List<String>,
        data: Map<String, Any>,
    ): ServiceCallResult {
        gateway.callService(domain, service, HaEntityMapper.serviceBody(ids, data))
        val states = ids.take(20).mapNotNull { id ->
            try {
                HaEntityMapper.toEntityInfo(gateway.state(id), null, allAttributes = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
        val target = if (ids.isEmpty()) "" else " on ${ids.joinToString(", ")}"
        return ServiceCallResult(
            domain = domain,
            service = service,
            entityIds = ids,
            message = "Called $domain.$service$target.",
            states = states,
        )
    }

    private fun requireEntityId(entityId: String): String {
        val id = entityId.trim()
        if (!HaEntityMapper.isEntityId(id)) {
            throw AppFunctionInvalidArgumentException("`$entityId` is not an entity id; ids look like `light.kitchen`. Use listEntities.")
        }
        return id
    }
}
