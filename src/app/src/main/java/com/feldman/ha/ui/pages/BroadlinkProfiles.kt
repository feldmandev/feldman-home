package com.feldman.ha.ui.pages

import android.content.Context
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import java.util.UUID

internal data class BroadlinkCommand(
    @SerializedName(value = "id", alternate = ["a"])
    val id: String,
    @SerializedName(value = "label", alternate = ["b"])
    val label: String,
    @SerializedName(value = "group", alternate = ["c"])
    val group: String,
    @SerializedName(value = "learned", alternate = ["d"])
    val learned: Boolean = false,
    @SerializedName(value = "rawCode", alternate = ["e"])
    val rawCode: String? = null
)

internal data class BroadlinkProfile(
    @SerializedName(value = "id", alternate = ["a"])
    val id: String = UUID.randomUUID().toString(),
    @SerializedName(value = "name", alternate = ["b"])
    val name: String,
    @SerializedName(value = "remoteEntityId", alternate = ["c"])
    val remoteEntityId: String,
    @SerializedName(value = "commandDevice", alternate = ["d"])
    val commandDevice: String,
    @SerializedName(value = "signalType", alternate = ["e"])
    val signalType: String,
    @SerializedName(value = "deviceType", alternate = ["f"])
    val deviceType: String,
    @SerializedName(value = "commands", alternate = ["g"])
    val commands: List<BroadlinkCommand>,
    @SerializedName(value = "minTemperature", alternate = ["h"])
    val minTemperature: Double? = null,
    @SerializedName(value = "maxTemperature", alternate = ["i"])
    val maxTemperature: Double? = null,
    @SerializedName(value = "temperatureStep", alternate = ["j"])
    val temperatureStep: Double? = null,
    @SerializedName(value = "fullStateRemote", alternate = ["k"])
    val fullStateRemote: Boolean = false,
    @SerializedName(value = "lanDeviceId", alternate = ["l"])
    val lanDeviceId: String? = null
)

internal object BroadlinkProfileStore {
    private const val PREFS = "broadlink_learning"
    private const val KEY_PROFILES = "profiles"
    private val gson = Gson()
    private val listType = object : TypeToken<List<BroadlinkProfile>>() {}.type

    fun load(context: Context): List<BroadlinkProfile> {
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PROFILES, null) ?: return emptyList()
        return runCatching { gson.fromJson<List<BroadlinkProfile>>(json, listType) }
            .getOrDefault(emptyList())
    }

    fun save(context: Context, profile: BroadlinkProfile) {
        val profiles = load(context).toMutableList()
        val index = profiles.indexOfFirst { it.id == profile.id }
        if (index >= 0) profiles[index] = profile else profiles += profile
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROFILES, gson.toJson(profiles))
            .apply()
    }

    fun delete(context: Context, profileId: String) {
        val profiles = load(context).filterNot { it.id == profileId }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROFILES, gson.toJson(profiles))
            .apply()
    }
}
