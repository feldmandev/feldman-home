package com.feldman.ha.ui.pages

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.feldman.clock.alarmui.ClockAlarmListContent
import com.feldman.ha.ui.cards.ClockAlarmBridgeController

@Composable
fun PhoneAlarmsSheet(editNextOnOpen: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val controller = remember(context) { ClockAlarmBridgeController(context) }
    ClockAlarmListContent(
        controller = controller,
        onDismiss = onDismiss,
        editNextOnOpen = editNextOnOpen,
        modifier = Modifier.fillMaxWidth().fillMaxHeight(0.86f)
    )
}
