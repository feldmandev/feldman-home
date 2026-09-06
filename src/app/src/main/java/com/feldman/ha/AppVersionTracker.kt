package com.feldman.ha

import android.content.Context
import androidx.core.content.edit

data class AppOpenVersion(
    val currentVersionCode: Int,
    val previousVersionCode: Int?,
    val wasUpdated: Boolean
)

object AppVersionTracker {
    private const val PREFS_NAME = "app_lifecycle"
    private const val KEY_LAST_OPENED_VERSION_CODE = "last_opened_version_code"
    private const val KEY_LAST_OPENED_VERSION_NAME = "last_opened_version_name"
    private const val KEY_PREVIOUS_VERSION_CODE = "previous_opened_version_code"
    private const val KEY_LAST_OPEN_WAS_UPDATE = "last_open_was_update"

    fun recordOpen(context: Context): AppOpenVersion {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previousVersionCode = if (prefs.contains(KEY_LAST_OPENED_VERSION_CODE)) {
            prefs.getInt(KEY_LAST_OPENED_VERSION_CODE, BuildConfig.VERSION_CODE)
        } else {
            null
        }
        val wasUpdated = previousVersionCode != null && BuildConfig.VERSION_CODE > previousVersionCode

        prefs.edit {
            previousVersionCode?.let { putInt(KEY_PREVIOUS_VERSION_CODE, it) }
            putInt(KEY_LAST_OPENED_VERSION_CODE, BuildConfig.VERSION_CODE)
            putString(KEY_LAST_OPENED_VERSION_NAME, BuildConfig.VERSION_NAME)
            putBoolean(KEY_LAST_OPEN_WAS_UPDATE, wasUpdated)
        }

        return AppOpenVersion(BuildConfig.VERSION_CODE, previousVersionCode, wasUpdated)
    }

    fun lastOpenWasUpdate(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_LAST_OPEN_WAS_UPDATE, false)
}
