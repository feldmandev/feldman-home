package com.feldman.ha.ui.standby

import android.content.Context
import android.content.res.Configuration
import android.graphics.Rect
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.feldman.ha.ui.cards.LocalPopupsAllowed
import kotlin.math.roundToInt

/** One native touch surface for the dashboard and every sheet, including forced orientation. */
internal class StandbyContentView(
    context: Context,
    private val orientation: HomeStandbyOrientation = HomeStandbyPreferences.orientation(context),
    content: @Composable () -> Unit
) : ViewGroup(context) {
    private var contentWidth by mutableIntStateOf(0)
    private var contentHeight by mutableIntStateOf(0)
    private var contentRotation by mutableFloatStateOf(0f)

    init {
        clipChildren = false
        keepStandbyInsetsStable()
        addView(ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val configuration = LocalConfiguration.current
                val effectiveConfiguration = remember(configuration, contentWidth, contentHeight) {
                    Configuration(configuration).apply {
                        if (contentWidth > 0 && contentHeight > 0) {
                            this.orientation = if (contentWidth > contentHeight) {
                                Configuration.ORIENTATION_LANDSCAPE
                            } else {
                                Configuration.ORIENTATION_PORTRAIT
                            }
                            screenWidthDp = (contentWidth / resources.displayMetrics.density).roundToInt()
                            screenHeightDp = (contentHeight / resources.displayMetrics.density).roundToInt()
                        }
                    }
                }
                CompositionLocalProvider(
                    LocalConfiguration provides effectiveConfiguration,
                    LocalPopupsAllowed provides (contentRotation == 0f)
                ) {
                    content()
                }
            }
        })
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        contentRotation = when {
            orientation == HomeStandbyOrientation.LANDSCAPE && width < height -> 90f
            orientation == HomeStandbyOrientation.PORTRAIT && width > height -> -90f
            else -> 0f
        }
        contentWidth = if (contentRotation == 0f) width else height
        contentHeight = if (contentRotation == 0f) height else width
        getChildAt(0).measure(
            MeasureSpec.makeMeasureSpec(contentWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(contentHeight, MeasureSpec.EXACTLY)
        )
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val child = getChildAt(0)
        val left = (width - child.measuredWidth) / 2
        val top = (height - child.measuredHeight) / 2
        child.layout(left, top, left + child.measuredWidth, top + child.measuredHeight)
        child.rotation = contentRotation

        // DreamOverlay's shade/wake recognizers monitor the whole display and can pilfer a
        // gesture after DOWN, sending CANCEL to Compose. Protect the interactive interior in
        // physical window coordinates; keep the outer edge available for system navigation.
        val edge = (24 * resources.displayMetrics.density).roundToInt()
        systemGestureExclusionRects = if (width > edge * 2 && height > edge * 2) {
            listOf(Rect(edge, edge, width - edge, height - edge))
        } else {
            emptyList()
        }
    }
}
