package com.feldman.ha

import android.content.Context
import android.util.Log
import com.feldman.ha.data.HAEntity
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The dashboard's last known entities, so the app can draw real cards on launch while the live
 * load runs. Only entities the dashboard uses are kept, which stays small even for large homes.
 */
object DashboardSnapshotCache {
    private const val TAG = "DashboardCache"
    private const val FILE_NAME = "dashboard_snapshot.json"
    private val gson = Gson()
    private val listType = object : TypeToken<List<HAEntity>>() {}.type

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE_NAME)

    suspend fun load(context: Context): List<HAEntity> = withContext(Dispatchers.IO) {
        val file = file(context)
        if (!file.isFile) return@withContext emptyList()
        runCatching { gson.fromJson<List<HAEntity>>(file.readText(), listType).orEmpty() }
            .onFailure { Log.w(TAG, "Discarding unreadable snapshot", it) }
            .getOrDefault(emptyList())
    }

    /** Drops the snapshot, e.g. after switching to another Home Assistant server. */
    fun clear(context: Context) {
        runCatching {
            file(context).delete()
            File(file(context).parentFile, "$FILE_NAME.tmp").delete()
        }.onFailure { Log.w(TAG, "Could not clear snapshot", it) }
    }

    /** Saves the entities in [ids]; a duplicated card's id carries a "#copy" suffix. */
    suspend fun save(context: Context, states: List<HAEntity>, ids: Collection<String>) {
        val wanted = ids.mapTo(HashSet()) { it.substringBefore('#') }
        if (wanted.isEmpty()) return
        val kept = states.filter { it.entity_id in wanted }
        if (kept.isEmpty()) return
        withContext(Dispatchers.IO) {
            runCatching {
                val target = file(context)
                val temp = File(target.parentFile, "$FILE_NAME.tmp")
                temp.writeText(gson.toJson(kept))
                temp.renameTo(target)
            }.onFailure { Log.w(TAG, "Could not save snapshot", it) }
        }
    }
}
