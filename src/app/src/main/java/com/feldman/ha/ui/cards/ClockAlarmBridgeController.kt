package com.feldman.ha.ui.cards

import android.content.Context
import android.net.Uri
import android.os.Bundle
import com.feldman.clock.alarmui.ClockAlarmBridgeContract
import com.feldman.clock.alarmui.ClockAlarmController
import com.feldman.clock.alarmui.ClockAlarmItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ClockAlarmBridgeController(context: Context) : ClockAlarmController {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver

    override suspend fun load(): List<ClockAlarmItem> = withContext(Dispatchers.IO) {
        val result = call(ClockAlarmBridgeContract.METHOD_LIST)
        @Suppress("DEPRECATION")
        result.getParcelableArrayList<Bundle>(ClockAlarmBridgeContract.KEY_ALARMS).orEmpty().map { alarm ->
            ClockAlarmItem(
                id = alarm.getLong(ClockAlarmBridgeContract.KEY_ID),
                hour = alarm.getInt(ClockAlarmBridgeContract.KEY_HOUR),
                minute = alarm.getInt(ClockAlarmBridgeContract.KEY_MINUTE),
                enabled = alarm.getBoolean(ClockAlarmBridgeContract.KEY_ENABLED),
                label = alarm.getString(ClockAlarmBridgeContract.KEY_LABEL).orEmpty(),
                repeatDays = alarm.getInt(ClockAlarmBridgeContract.KEY_REPEAT_DAYS)
            )
        }
    }

    override suspend fun create(hour: Int, minute: Int) = withContext(Dispatchers.IO) {
        call(ClockAlarmBridgeContract.METHOD_CREATE, timeExtras(hour, minute))
        Unit
    }

    override suspend fun updateTime(id: Long, hour: Int, minute: Int) = withContext(Dispatchers.IO) {
        call(ClockAlarmBridgeContract.METHOD_UPDATE_TIME, timeExtras(hour, minute).apply {
            putLong(ClockAlarmBridgeContract.KEY_ID, id)
        })
        Unit
    }

    override suspend fun setEnabled(id: Long, enabled: Boolean) = withContext(Dispatchers.IO) {
        call(ClockAlarmBridgeContract.METHOD_SET_ENABLED, Bundle().apply {
            putLong(ClockAlarmBridgeContract.KEY_ID, id)
            putBoolean(ClockAlarmBridgeContract.KEY_ENABLED, enabled)
        })
        Unit
    }

    override suspend fun delete(id: Long) = withContext(Dispatchers.IO) {
        call(ClockAlarmBridgeContract.METHOD_DELETE, Bundle().apply {
            putLong(ClockAlarmBridgeContract.KEY_ID, id)
        })
        Unit
    }

    private fun call(method: String, extras: Bundle? = null): Bundle {
        val authority = listOf(
            "com.feldman.clock.alarm-bridge",
            "com.feldman.clock.debug.alarm-bridge"
        ).firstOrNull { appContext.packageManager.resolveContentProvider(it, 0) != null }
            ?: error("Feldman Clock is not installed")
        return resolver.call(Uri.parse("content://$authority"), method, null, extras)
            ?: Bundle.EMPTY
    }

    private fun timeExtras(hour: Int, minute: Int) = Bundle().apply {
        putInt(ClockAlarmBridgeContract.KEY_HOUR, hour)
        putInt(ClockAlarmBridgeContract.KEY_MINUTE, minute)
    }
}
