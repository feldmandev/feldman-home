package com.feldman.ha.appfunctions

import androidx.appfunctions.AppFunctionContext
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.appfunctions.service.AppFunction
import kotlinx.coroutines.CancellationException

/**
 * The screensaver's cards: Feldman Home's Android screensaver (dream) shows a dashboard of its
 * own. Changes show the next time the screensaver starts.
 */
class ScreensaverFunctions(
    private val store: ScreensaverCardsStore,
    private val gateway: HomeAssistantGateway,
) {

    /**
     * Lists the cards on the screensaver dashboard, with their saved grid cells.
     *
     * @param appFunctionContext The context in which the AppFunction is executed.
     * @return Every card, entity cards first.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun listScreensaverItems(appFunctionContext: AppFunctionContext): List<ScreensaverItem> =
        store.list(liveNames()).map { it.toItem() }

    /**
     * Adds a card for a Home Assistant entity to the screensaver. If the screensaver already shows
     * the entity, this adds a second card for it.
     *
     * @param appFunctionContext The context in which the AppFunction is executed.
     * @param entityId The entity id, from listEntities.
     * @return The new card.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun addScreensaverItem(appFunctionContext: AppFunctionContext, entityId: String): ScreensaverItem {
        val id = entityId.trim()
        if (!HaEntityMapper.isEntityId(id)) {
            throw AppFunctionInvalidArgumentException("`$entityId` is not an entity id; ids look like `light.kitchen`.")
        }
        // The standby dashboard only shows entities Home Assistant reports.
        val entity = gateway.states().firstOrNull { it.entity_id == id }
            ?: throw AppFunctionElementNotFoundException("Home Assistant has no entity $id. Use listEntities.")
        val itemId = store.addEntity(id)
        return item(itemId, mapOf(id to HaEntityMapper.friendlyName(entity)))
    }

    /**
     * Adds a clock card to the screensaver.
     *
     * @param appFunctionContext The context in which the AppFunction is executed.
     * @return The new card.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun addScreensaverClock(appFunctionContext: AppFunctionContext): ScreensaverItem =
        item(store.addClock(), emptyMap())

    /**
     * Destructive: removes a card from the screensaver, with its name and card settings.
     *
     * @param appFunctionContext The context in which the AppFunction is executed.
     * @param itemId The card's itemId, from listScreensaverItems.
     * @return The card that was removed.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun removeScreensaverItem(appFunctionContext: AppFunctionContext, itemId: String): ScreensaverItem {
        val card = store.list(liveNames()).firstOrNull { it.itemId == itemId } ?: notFound(itemId)
        store.remove(itemId)
        return card.toItem()
    }

    /**
     * Moves a screensaver card to a grid cell. Cards it lands on are pushed down; a column past
     * the grid's edge is pulled back in. Column 0, row 0 is the top left.
     *
     * @param appFunctionContext The context in which the AppFunction is executed.
     * @param itemId The card's itemId, from listScreensaverItems.
     * @param column The target column, 0 or more.
     * @param row The target row, 0 or more.
     * @param orientation portrait, landscape or both; omit for both.
     * @return The card with its new cells.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun moveScreensaverItem(
        appFunctionContext: AppFunctionContext,
        itemId: String,
        column: Int,
        row: Int,
        orientation: String? = null,
    ): ScreensaverItem {
        val target = when (orientation?.trim()?.lowercase()) {
            null, "", "both" -> ScreensaverCardsStore.Orientation.BOTH
            "portrait" -> ScreensaverCardsStore.Orientation.PORTRAIT
            "landscape" -> ScreensaverCardsStore.Orientation.LANDSCAPE
            else -> throw AppFunctionInvalidArgumentException("orientation must be portrait, landscape or both.")
        }
        if (column < 0 || row < 0) throw AppFunctionInvalidArgumentException("column and row must be 0 or more.")
        if (!store.move(itemId, column, row, target)) notFound(itemId)
        return item(itemId, liveNames())
    }

    /** Entity names from Home Assistant, or none when it cannot be reached. */
    private suspend fun liveNames(): Map<String, String> = try {
        gateway.states().associate { it.entity_id to HaEntityMapper.friendlyName(it) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyMap()
    }

    private fun item(itemId: String, names: Map<String, String>): ScreensaverItem =
        (store.list(names).firstOrNull { it.itemId == itemId } ?: notFound(itemId)).toItem()

    private fun notFound(itemId: String): Nothing {
        val known = store.list().joinToString(", ") { it.itemId }.ifEmpty { "none" }
        throw AppFunctionElementNotFoundException("No screensaver card `$itemId`. Cards: $known.")
    }

    private fun ScreensaverCardsStore.Card.toItem() = ScreensaverItem(
        itemId = itemId,
        kind = kind,
        entityId = entityId,
        name = name,
        pageId = pageId,
        portraitColumn = portrait?.first ?: -1,
        portraitRow = portrait?.second ?: -1,
        landscapeColumn = landscape?.first ?: -1,
        landscapeRow = landscape?.second ?: -1,
    )
}
