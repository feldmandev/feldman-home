package com.feldman.ha.ui.pages

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf

object DashboardFullscreenSetting {
    private const val PREF_KEY = "dashboard_fullscreen"
    private val revision = mutableIntStateOf(0)

    fun isEnabled(context: Context): Boolean {
        revision.intValue
        return context.getSharedPreferences("ha_prefs", Context.MODE_PRIVATE)
            .getBoolean(PREF_KEY, false)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences("ha_prefs", Context.MODE_PRIVATE)
            .edit().putBoolean(PREF_KEY, enabled).apply()
        revision.intValue++
    }
}
