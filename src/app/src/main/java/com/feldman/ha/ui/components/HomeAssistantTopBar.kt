package com.feldman.ha.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.feldman.ha.data.HAEntity
import com.feldman.ha.R
import com.feldman.motion.rememberExpressiveDesign
import com.feldman.motion.MotionButton
import com.feldman.motion.MotionButtonState
import com.feldman.motion.rememberSymbolPainter


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeAssistantTopBar(
    onShowCameras: () -> Unit,
    onShowSettings: () -> Unit,
    isCameraOpen: Boolean,
    onEnterFullscreen: () -> Unit,
    edit: Boolean = false,
    editProgress: Float = if (edit) 1f else 0f,
    containerColor: Color? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val expressiveCanvas = rememberExpressiveDesign()
    val modeProgress = editProgress.coerceIn(0f, 1f)
    val topBarContainerColor = containerColor ?: if (expressiveCanvas) {
        Color.Transparent
    } else {
        colorScheme.surfaceContainerHigh
    }
    val titleColor = if (expressiveCanvas) {
        lerp(colorScheme.primary, colorScheme.tertiary, modeProgress)
    } else {
        colorScheme.onSurface
    }
    val actionContainerColor = if (expressiveCanvas) {
        lerp(colorScheme.primary, colorScheme.tertiary, modeProgress)
    } else {
        colorScheme.primary
    }
    val actionContentColor = if (expressiveCanvas) {
        lerp(colorScheme.onPrimary, colorScheme.onTertiary, modeProgress)
    } else {
        colorScheme.onPrimary
    }
    
    TopAppBar(
        title = {
//            Row(verticalAlignment = Alignment.CenterVertically) {
//                Image(
//                    painter = painterResource(id = R.drawable.ic_icon),
//                    contentDescription = "Logo",
//                    modifier = Modifier.size(26.dp),
//                    colorFilter = ColorFilter.tint(colorScheme.primary)
//                )
//                Spacer(Modifier.width(12.dp))
//                Text(
//                    text = "Feldman Home",
//                    color = colorScheme.onSurface,
//                    fontFamily = feldmanFont(width = 120f, weight = 700)
//                )
//            }
            AppPageTitle("Feldman Home", color = titleColor)
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = topBarContainerColor,
            titleContentColor = titleColor,
            actionIconContentColor = actionContentColor
        ),
        actions = {
            val actionState = MotionButtonState(
                backgroundColor = actionContainerColor,
                contentColor = actionContentColor,
                cornerRadius = 100f,
                outlineWidth = 0.dp
            )
            MotionButton(
                onClick = onEnterFullscreen,
                icon = rememberSymbolPainter("fullscreen", grad = 100f, opsz = 28f, wght = 700),
                modifier = Modifier.size(48.dp),
                width = 48.dp,
                height = 48.dp,
                iconSize = 24.dp,
                contentPadding = PaddingValues(0.dp),
                defaultState = actionState
            )
            Spacer(Modifier.width(6.dp))
            MotionButton(
                onClick = onShowSettings,
                icon = rememberSymbolPainter("settings"),
                modifier = Modifier.size(48.dp),
                width = 48.dp,
                height = 48.dp,
                iconSize = 24.dp,
                contentPadding = PaddingValues(0.dp),
                defaultState = actionState
            )
        }
    )
}
