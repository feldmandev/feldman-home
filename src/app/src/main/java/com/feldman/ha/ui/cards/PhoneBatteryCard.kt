package com.feldman.ha.ui.cards

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.feldman.motion.rememberSymbolPainter

private data class PhoneBatteryState(
    val percentage: Int? = null,
    val charging: Boolean = false,
    val status: String = "Battery unavailable"
)

@Composable
fun PhoneBatteryCard(modifier: Modifier = Modifier) {
    val battery = rememberPhoneBatteryState()
    val scheme = MaterialTheme.colorScheme
    val percentage = battery.percentage?.let { "$it%" } ?: "—"

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(cardBackgroundColor())
    ) {
        val compact = maxHeight < 140.dp
        if (compact) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = rememberSymbolPainter(if (battery.charging) "battery_charging_full" else "battery_full"),
                    contentDescription = null,
                    tint = if (battery.charging) scheme.primary else scheme.onSurfaceVariant,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = percentage,
                    color = scheme.onSurface,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = battery.status,
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    painter = rememberSymbolPainter(if (battery.charging) "battery_charging_full" else "battery_full"),
                    contentDescription = null,
                    tint = if (battery.charging) scheme.primary else scheme.onSurfaceVariant,
                    modifier = Modifier.size(46.dp)
                )
                Text(
                    text = percentage,
                    color = scheme.onSurface,
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = battery.status,
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
    }
}

@Composable
private fun rememberPhoneBatteryState(): PhoneBatteryState {
    val context = LocalContext.current
    var state by remember { mutableStateOf(PhoneBatteryState()) }

    DisposableEffect(context) {
        fun update(intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val percentage = if (level >= 0 && scale > 0) level * 100 / scale else null
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            val statusText = when {
                status == BatteryManager.BATTERY_STATUS_FULL -> "Fully charged"
                charging && plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless charging"
                charging -> "Charging"
                status == BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
                status == BatteryManager.BATTERY_STATUS_DISCHARGING -> "On battery"
                else -> "Battery unavailable"
            }
            state = PhoneBatteryState(percentage, charging, statusText)
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = update(intent)
        }
        val initial = context.registerReceiver(
            receiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            Context.RECEIVER_NOT_EXPORTED
        )
        update(initial)
        onDispose { context.unregisterReceiver(receiver) }
    }

    return state
}
