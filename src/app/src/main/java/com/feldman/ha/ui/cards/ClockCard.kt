package com.feldman.ha.ui.cards

import android.app.AlarmManager
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.AlarmClock
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.feldman.motion.MotionButton
import com.feldman.motion.MotionButtonState
import com.feldman.motion.rememberSymbolPainter
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Date
import java.util.Locale

// Config keys for the clock card (see the "clock" spec in WidgetDefinitions).
const val CLOCK_SHOW_SECONDS_KEY = "clock_show_seconds"
const val CLOCK_SHOW_DATE_KEY = "clock_show_date"
const val CLOCK_SHOW_NEXT_ALARM_KEY = "clock_show_next_alarm"
const val CLOCK_STYLE_KEY = "clock_style"
const val CLOCK_DATE_FORMAT_KEY = "clock_date_format"
const val CLOCK_HOUR_COLOR_KEY = "clock_hour_color"
const val CLOCK_MINUTE_COLOR_KEY = "clock_minute_color"
const val CLOCK_DATE_COLOR_KEY = "clock_date_color"
const val CLOCK_ALARM_COLOR_KEY = "clock_alarm_color"
const val CLOCK_SCALE_KEY = "clock_scale"
const val CLOCK_WEIGHT_KEY = "clock_weight"
const val CLOCK_WIDTH_KEY = "clock_width"
const val CLOCK_WIDTH_VALUE_KEY = "clock_width_value"
const val CLOCK_ROUNDNESS_KEY = "clock_roundness"
const val CLOCK_TIME_SPACING_KEY = "clock_time_spacing"
const val CLOCK_DATE_SIZE_KEY = "clock_date_size"
const val CLOCK_DATE_SPACING_KEY = "clock_date_spacing"

fun defaultClockFaceConfig(): Map<String, Any> = mapOf(
    CLOCK_STYLE_KEY to ClockFaceStyle.SPLIT_12.id,
    CLOCK_SHOW_SECONDS_KEY to false,
    CLOCK_SHOW_DATE_KEY to true,
    CLOCK_SHOW_NEXT_ALARM_KEY to true,
    CLOCK_DATE_FORMAT_KEY to "EEE, MMM d",
    CLOCK_SCALE_KEY to 100,
    CLOCK_WEIGHT_KEY to 100,
    CLOCK_WIDTH_KEY to "auto",
    CLOCK_WIDTH_VALUE_KEY to 100,
    CLOCK_ROUNDNESS_KEY to 100,
    CLOCK_TIME_SPACING_KEY to 0,
    CLOCK_DATE_SIZE_KEY to 100,
    CLOCK_DATE_SPACING_KEY to 0
)

/**
 * Hosts can swap the clock face while keeping the card chrome, grid behavior and settings
 * identical (the Clock app renders its own standby clock design here). Receives the card
 * config so face options (seconds/date) still come from the shared card settings.
 */
val LocalClockCardFace = androidx.compose.runtime.compositionLocalOf<(@Composable (config: Map<String, Any>) -> Unit)?> { null }

/**
 * A standalone clock card: a synthetic "clock.card_<uuid>" entity rendered as a live
 * digital clock. All options live in the shared card-config map like every other card.
 */
@Composable
fun ClockCard(
    config: Map<String, Any>,
    modifier: Modifier = Modifier,
    isEdit: Boolean = false
) {
    val faceOverride = LocalClockCardFace.current
    if (faceOverride != null) {
        androidx.compose.foundation.layout.Box(
            modifier = modifier
                .fillMaxSize()
                .background(cardBackgroundColor())
        ) {
            faceOverride(config)
        }
        return
    }

    val context = LocalContext.current
    val alarmActions = LocalPhoneAlarmActions.current
    val showSeconds = config[CLOCK_SHOW_SECONDS_KEY] as? Boolean ?: false
    val showNextAlarm = config[CLOCK_SHOW_NEXT_ALARM_KEY] as? Boolean ?: true

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val nextAlarm = rememberNextPhoneAlarm(showNextAlarm)
    LaunchedEffect(showSeconds) {
        while (isActive) {
            nowMillis = System.currentTimeMillis()
            val periodMs = if (showSeconds) 1_000L else 60_000L
            delay(periodMs - (System.currentTimeMillis() % periodMs) + 5)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(cardBackgroundColor())
            .then(
                if (showNextAlarm && !isEdit) Modifier.clickable {
                    alarmActions?.showAlarms?.invoke() ?: showAlarmList(context)
                }
                else Modifier
            )
    ) {
        ClockFace(
            nowMillis = nowMillis,
            nextAlarmText = nextAlarm?.text,
            config = config,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
fun PhoneAlarmCard(
    modifier: Modifier = Modifier,
    isEdit: Boolean = false
) {
    val context = LocalContext.current
    val alarmActions = LocalPhoneAlarmActions.current
    val nextAlarm = rememberNextPhoneAlarm(true)
    val scheme = MaterialTheme.colorScheme
    val buttonState = MotionButtonState(
        backgroundColor = scheme.primary,
        contentColor = scheme.onPrimary,
        cornerRadius = 100f,
        outlineWidth = 0.dp
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(cardBackgroundColor())
            .then(
                if (isEdit) Modifier else Modifier.clickable {
                    alarmActions?.showAlarms?.invoke() ?: showAlarmList(context)
                }
            )
    ) {
        val cardHeight = maxHeight
        if (cardHeight < 150.dp) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = rememberSymbolPainter("alarm"),
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(32.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = nextAlarm?.timeText ?: "No alarm",
                        color = scheme.onSurface,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Clip
                    )
                    if (cardHeight >= 72.dp) {
                        Text(
                            text = nextAlarm?.dateText ?: "Tap + to create one",
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                if (nextAlarm != null) {
                    MotionButton(
                        icon = "alarm_off",
                        onClick = { alarmActions?.disableNextAlarm?.invoke() ?: disableNextAlarm(context) },
                        enabled = !isEdit,
                        height = 44.dp,
                        width = 44.dp,
                        iconSize = 21.dp,
                        defaultState = buttonState
                    )
                }
                if (nextAlarm == null) {
                    MotionButton(
                        icon = "add_alarm",
                        onClick = { alarmActions?.editNextAlarm?.invoke() ?: editNextAlarm(context) },
                        enabled = !isEdit,
                        height = 44.dp,
                        width = 44.dp,
                        iconSize = 21.dp,
                        defaultState = buttonState.copy(
                            backgroundColor = scheme.secondaryContainer,
                            contentColor = scheme.onSecondaryContainer
                        )
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    painter = rememberSymbolPainter("alarm"),
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(42.dp)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = nextAlarm?.timeText ?: "No alarm scheduled",
                    color = scheme.onSurface,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = nextAlarm?.dateText ?: "Tap the button to create an alarm",
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MotionButton(
                        modifier = Modifier.weight(1f),
                        text = if (nextAlarm == null) "New alarm" else "Disable",
                        icon = if (nextAlarm == null) "add_alarm" else "alarm_off",
                        onClick = {
                            if (nextAlarm == null) {
                                alarmActions?.editNextAlarm?.invoke() ?: editNextAlarm(context)
                            } else {
                                alarmActions?.disableNextAlarm?.invoke() ?: disableNextAlarm(context)
                            }
                        },
                        enabled = !isEdit,
                        height = 52.dp,
                        fontSize = 16.sp,
                        iconSize = 20.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        defaultState = buttonState
                    )
                }
            }
        }
    }
}

private data class NextPhoneAlarm(
    val text: String,
    val timeText: String,
    val dateText: String
)

@Composable
private fun rememberNextPhoneAlarm(enabled: Boolean): NextPhoneAlarm? {
    val context = LocalContext.current
    var nextAlarm by remember { mutableStateOf<NextPhoneAlarm?>(null) }
    DisposableEffect(context, enabled) {
        if (!enabled) {
            nextAlarm = null
            onDispose { }
        } else {
            fun refreshAlarm() {
                nextAlarm = nextPhoneAlarm(context)
            }
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = refreshAlarm()
            }
            val filter = IntentFilter().apply {
                addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_LOCALE_CHANGED)
            }
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            refreshAlarm()
            onDispose { context.unregisterReceiver(receiver) }
        }
    }
    return nextAlarm
}

private fun nextPhoneAlarm(context: Context): NextPhoneAlarm? {
    val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return null
    val info = runCatching { alarmManager.nextAlarmClock }.getOrNull() ?: return null
    val locale = Locale.getDefault()
    val timePattern = DateFormat.getBestDateTimePattern(
        locale,
        if (DateFormat.is24HourFormat(context)) "Hm" else "hma"
    )
    val datePattern = DateFormat.getBestDateTimePattern(locale, "EEEEMMMd")
    val combinedPattern = DateFormat.getBestDateTimePattern(
        locale,
        if (DateFormat.is24HourFormat(context)) "EEEHm" else "EEEhma"
    )
    val date = Date(info.triggerTime)
    return NextPhoneAlarm(
        text = DateFormat.format(combinedPattern, date).toString(),
        timeText = DateFormat.format(timePattern, date).toString(),
        dateText = DateFormat.format(datePattern, date).toString()
    )
}

private fun showSystemAlarms(context: Context) {
    startPreferredClockIntent(context, Intent(AlarmClock.ACTION_SHOW_ALARMS))
}

private fun showAlarmList(context: Context) {
    if (!startPreferredClockAction(context, "com.feldman.clock.action.SHOW_ALARM_LIST")) {
        showSystemAlarms(context)
    }
}

private fun editNextAlarm(context: Context) {
    if (!startPreferredClockAction(context, "com.feldman.clock.action.EDIT_NEXT_ALARM")) {
        startPreferredClockIntent(context, Intent(AlarmClock.ACTION_SET_ALARM))
    }
}

private fun disableNextAlarm(context: Context) {
    if (!startPreferredClockAction(context, "com.feldman.clock.action.DISABLE_NEXT_ALARM")) {
        startPreferredClockIntent(
            context,
            Intent(AlarmClock.ACTION_DISMISS_ALARM).putExtra(
                AlarmClock.EXTRA_ALARM_SEARCH_MODE,
                AlarmClock.ALARM_SEARCH_MODE_NEXT
            )
        )
    }
}

private fun startPreferredClockAction(context: Context, action: String): Boolean {
    val packages = listOf("com.feldman.clock", "com.feldman.clock.debug")
    return packages.any { packageName ->
        runCatching {
            val intent = Intent(action)
                .setPackage(packageName)
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }.isSuccess
    }
}

private fun startPreferredClockIntent(context: Context, intent: Intent) {
    val packages = listOf("com.feldman.clock", "com.feldman.clock.debug")
    packages.forEach { packageName ->
        val opened = runCatching {
            context.startActivity(
                Intent(intent)
                    .setPackage(packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.isSuccess
        if (opened) return
    }
    runCatching {
        context.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
