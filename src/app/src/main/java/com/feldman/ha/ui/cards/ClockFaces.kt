package com.feldman.ha.ui.cards

import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.RectF as AndroidRectF
import android.graphics.Typeface
import android.os.SystemClock
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath
import com.feldman.motion.feldmanFont
import com.feldman.motion.rememberSymbolPainter
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class ClockFaceStyle(val id: String, val label: String) {
    SPLIT_12("split_12", "12h stacked"),
    SPLIT_24("split_24", "24h side"),
    ANALOG("analog", "Analog");

    companion object {
        fun from(value: Any?): ClockFaceStyle = entries.firstOrNull { it.id == value } ?: SPLIT_12
    }
}

@Composable
internal fun ClockFace(
    nowMillis: Long,
    nextAlarmText: String?,
    config: Map<String, Any>,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val style = ClockFaceStyle.from(config[CLOCK_STYLE_KEY])
    val time = remember(nowMillis) {
        Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault()).toLocalTime()
    }
    val datePattern = config[CLOCK_DATE_FORMAT_KEY] as? String ?: "EEE, MMM d"
    val dateText = remember(nowMillis, datePattern) {
        DateFormat.format(datePattern, Date(nowMillis)).toString()
    }
    val hourColor = config.color(CLOCK_HOUR_COLOR_KEY, scheme.primary)
    val minuteColor = config.color(CLOCK_MINUTE_COLOR_KEY, scheme.onSurface)
    val dateColor = config.color(CLOCK_DATE_COLOR_KEY, scheme.onSurfaceVariant)
    val alarmColor = config.color(CLOCK_ALARM_COLOR_KEY, scheme.tertiary)
    val showDate = config[CLOCK_SHOW_DATE_KEY] as? Boolean ?: true
    val showSeconds = config[CLOCK_SHOW_SECONDS_KEY] as? Boolean ?: false
    val dateScale = config.percent(CLOCK_DATE_SIZE_KEY, 100)
    val dateSpacing = config.number(CLOCK_DATE_SPACING_KEY, 0).toFloat()
    val clockWeight = config.percent(CLOCK_WEIGHT_KEY, 100)
    val clockWidthMode = config[CLOCK_WIDTH_KEY] as? String ?: "auto"
    val autoWidth = clockWidthMode == "auto"
    val clockWidth = (config[CLOCK_WIDTH_VALUE_KEY] as? Number)?.toFloat()?.div(100f)
        ?: when (config[CLOCK_WIDTH_KEY] as? String) {
            "thin" -> 0.5f
            "wide" -> 1.9f
            else -> 1f
        }
    val clockRoundness = config.percent(CLOCK_ROUNDNESS_KEY, 100)
    val timeSpacing = config.number(CLOCK_TIME_SPACING_KEY, 0).toFloat()
    val scale = config.percent(CLOCK_SCALE_KEY, 100)

    when (style) {
        ClockFaceStyle.SPLIT_12,
        ClockFaceStyle.SPLIT_24 -> SplitClockFace(
            time = time,
            hourColor = hourColor,
            minuteColor = minuteColor,
            dateText = dateText,
            dateColor = dateColor,
            showDate = showDate,
            nextAlarmText = nextAlarmText,
            nextAlarmColor = alarmColor,
            dateScale = dateScale,
            dateSpacing = dateSpacing,
            clockWeight = clockWeight,
            clockWidth = clockWidth,
            autoWidth = autoWidth,
            clockRoundness = clockRoundness,
            timeSpacing = timeSpacing,
            is24Hour = style == ClockFaceStyle.SPLIT_24,
            userScale = scale,
            modifier = modifier
        )
        ClockFaceStyle.ANALOG -> AnalogClockFace(
            time = time,
            hourColor = hourColor,
            minuteColor = minuteColor,
            secondColor = alarmColor,
            dateText = dateText,
            dateColor = dateColor,
            showDate = showDate,
            nextAlarmText = nextAlarmText,
            nextAlarmColor = alarmColor,
            showSeconds = showSeconds,
            clockWeight = clockWeight,
            clockWidth = clockWidth,
            clockRoundness = clockRoundness,
            dateScale = dateScale,
            userScale = scale,
            modifier = modifier
        )
    }
}

private fun Map<String, Any>.number(key: String, default: Int): Number =
    this[key] as? Number ?: default

private fun Map<String, Any>.percent(key: String, default: Int): Float =
    number(key, default).toFloat() / 100f

private fun Map<String, Any>.color(key: String, fallback: Color): Color =
    (this[key] as? Number)?.toInt()?.let(::Color) ?: fallback

@Composable
private fun SplitClockFace(
    time: LocalTime,
    hourColor: Color,
    minuteColor: Color,
    dateText: String,
    dateColor: Color,
    showDate: Boolean,
    nextAlarmText: String?,
    nextAlarmColor: Color,
    dateScale: Float,
    dateSpacing: Float,
    clockWeight: Float,
    clockWidth: Float,
    autoWidth: Boolean,
    clockRoundness: Float,
    timeSpacing: Float,
    is24Hour: Boolean,
    userScale: Float,
    modifier: Modifier = Modifier
) {
    val hours = time.format(DateTimeFormatter.ofPattern(if (is24Hour) "HH" else "hh"))
    val minutes = time.format(DateTimeFormatter.ofPattern("mm"))
    val period = time.format(DateTimeFormatter.ofPattern("a"))
    val weightScale = clockWeight.coerceIn(0.7f, 1.3f)
    fun scaledWeight(base: Int) = (base * weightScale).roundToInt().coerceIn(100, 900)
    val scaledRoundness = (100f * clockRoundness.coerceIn(0f, 2f)).coerceIn(0f, 200f)
    val hourWeight = scaledWeight(if (is24Hour) 800 else 600)
    val minuteWeight = scaledWeight(800)
    val density = LocalDensity.current
    val context = LocalContext.current
    val baseTypeface = remember(context) {
        context.resources.getFont(com.feldman.motion.R.font.feldman_font)
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize().padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        val hasSupportingInfo = showDate || !nextAlarmText.isNullOrEmpty()
        val layoutScale = userScale.coerceIn(0.5f, 1.5f)
        // Breathing room on the horizontal axis expressed the same way as the vertical one
        // below, so both insets come out equal. This was a flat 12dp, which had no vertical
        // counterpart: the auto width solver fits the digits at full height, so height is always
        // tight and every bit of that fixed 12dp showed up as extra space at the sides.
        val safeMaxWidth = (maxWidth * 0.97f).coerceAtLeast(1.dp)
        val clockHeight = maxHeight * (
            (if (hasSupportingInfo) 0.86f else 0.97f) * layoutScale
        ).coerceAtMost(0.97f)
        val renderedClockWidth = safeMaxWidth * layoutScale.coerceAtMost(1f)
        val dateHeight = maxHeight * 0.10f
        val rowWidthPx = with(density) { renderedClockWidth.toPx() }
        val rowHeightPx = with(density) { clockHeight.toPx() }
        val dateHeightPx = with(density) { dateHeight.toPx() }
        val alarmHeight = dateHeight * 0.52f
        val timeSpacingPx = with(density) {
            (timeSpacing.coerceIn(0f, 24f) + 4f).dp.toPx()
        }
        val selectedFontWidth = remember(
            autoWidth,
            clockWidth,
            baseTypeface,
            hourWeight,
            minuteWeight,
            scaledRoundness,
            rowWidthPx,
            rowHeightPx,
            timeSpacingPx,
            is24Hour
        ) {
            if (autoWidth) {
                automaticClockFontWidth(
                    baseTypeface = baseTypeface,
                    hourWeight = hourWeight,
                    minuteWeight = minuteWeight,
                    roundness = scaledRoundness,
                    availableWidthPx = rowWidthPx,
                    availableHeightPx = rowHeightPx,
                    spacingPx = timeSpacingPx,
                    is24Hour = is24Hour
                )
            } else {
                (clockWidth * 100f).coerceIn(25f, 151f)
            }
        }
        val availableWidthPx = (rowWidthPx - timeSpacingPx).coerceAtLeast(0f)
        // Split the row in the ratio the glyphs actually occupy, not a fixed 60/40. A fixed split
        // caps the font at whichever half runs out of room first and leaves the other half
        // part-empty, and that leftover is what showed up as wider gaps at the sides of the card.
        val hourBoxWidthPx = availableWidthPx * clockHourWidthFraction(
            baseTypeface = baseTypeface,
            hourWeight = hourWeight,
            minuteWeight = minuteWeight,
            width = selectedFontWidth,
            roundness = scaledRoundness,
            is24Hour = is24Hour
        )
        val minuteStartPx = hourBoxWidthPx + timeSpacingPx
        val rightBoxWidthPx = (rowWidthPx - minuteStartPx).coerceAtLeast(1f)
        val hourCapacity = remember(
            hours,
            baseTypeface,
            hourWeight,
            selectedFontWidth,
            scaledRoundness,
            hourBoxWidthPx,
            rowHeightPx
        ) {
            fitClockGlyph(
                text = hours,
                baseTypeface = baseTypeface,
                weight = hourWeight,
                width = selectedFontWidth,
                roundness = scaledRoundness,
                maxWidthPx = hourBoxWidthPx,
                maxHeightPx = rowHeightPx
            )
        }
        val minuteCapacity = remember(
            minutes,
            baseTypeface,
            minuteWeight,
            selectedFontWidth,
            scaledRoundness,
            rightBoxWidthPx,
            rowHeightPx
        ) {
            fitClockGlyph(
                text = minutes,
                baseTypeface = baseTypeface,
                weight = minuteWeight,
                width = selectedFontWidth,
                roundness = scaledRoundness,
                maxWidthPx = rightBoxWidthPx,
                maxHeightPx = rowHeightPx
            )
        }
        val minuteHeightFraction = 0.60f
        val targetHourHeightPx = if (is24Hour) {
            hourCapacity.inkBounds.height()
        } else {
            minOf(
                hourCapacity.inkBounds.height(),
                minuteCapacity.inkBounds.height() / minuteHeightFraction
            )
        }
        val hourGlyph = if (is24Hour) hourCapacity else remember(
            hours,
            baseTypeface,
            hourWeight,
            selectedFontWidth,
            scaledRoundness,
            hourBoxWidthPx,
            targetHourHeightPx
        ) {
            fitClockGlyph(
                text = hours,
                baseTypeface = baseTypeface,
                weight = hourWeight,
                width = selectedFontWidth,
                roundness = scaledRoundness,
                maxWidthPx = hourBoxWidthPx,
                maxHeightPx = targetHourHeightPx
            )
        }
        val minuteSlotHeightPx = if (is24Hour) rowHeightPx else (
            hourGlyph.inkBounds.height() * minuteHeightFraction
        )
        val minuteGlyph = if (is24Hour) minuteCapacity else remember(
            minutes,
            baseTypeface,
            minuteWeight,
            selectedFontWidth,
            scaledRoundness,
            rightBoxWidthPx,
            minuteSlotHeightPx
        ) {
            fitClockGlyph(
                text = minutes,
                baseTypeface = baseTypeface,
                weight = minuteWeight,
                width = selectedFontWidth,
                roundness = scaledRoundness,
                maxWidthPx = rightBoxWidthPx,
                maxHeightPx = minuteSlotHeightPx
            )
        }
        val periodHorizontalPaddingPx = with(density) { 2.dp.toPx() }
        val stackGapPx = if (is24Hour) 0f else hourGlyph.inkBounds.height() * 0.06f
        val periodPillHeightPx = if (is24Hour) 0f else (
            hourGlyph.inkBounds.height() * 0.34f
        ).coerceAtLeast(1f)
        val periodVerticalPaddingPx = periodPillHeightPx * 0.16f
        val periodGlyph = if (is24Hour) null else remember(
            period,
            baseTypeface,
            selectedFontWidth,
            scaledRoundness,
            minuteGlyph.inkBounds.width(),
            periodPillHeightPx,
            periodHorizontalPaddingPx,
            periodVerticalPaddingPx
        ) {
            fitClockGlyph(
                text = period,
                baseTypeface = baseTypeface,
                weight = scaledWeight(850),
                width = selectedFontWidth,
                roundness = scaledRoundness,
                maxWidthPx = (
                    minuteGlyph.inkBounds.width() - periodHorizontalPaddingPx * 2f
                ).coerceAtLeast(1f),
                maxHeightPx = (periodPillHeightPx - periodVerticalPaddingPx * 2f).coerceAtLeast(1f)
            )
        }
        val periodPillWidthPx = if (periodGlyph == null) 0f else minuteGlyph.inkBounds.width()
        val timeLeftPx = hourBoxWidthPx - hourGlyph.inkBounds.width()
        val timeRightPx = minuteStartPx + maxOf(minuteGlyph.inkBounds.width(), periodPillWidthPx)
        val timeOffsetX = rowWidthPx / 2f - (timeLeftPx + timeRightPx) / 2f
        val supportingOffsetY = (
            rowHeightPx * if (is24Hour) 0.23f else 0.32f +
                with(density) { dateSpacing.coerceIn(0f, 24f).dp.toPx() } +
                dateHeightPx * 0.30f
        ).roundToInt()
        val alarmOffsetY = supportingOffsetY + if (showDate) {
            (dateHeightPx * 0.55f).roundToInt()
        } else 0

        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.width(renderedClockWidth).height(clockHeight)) {
                val centerY = size.height / 2f
                val hourBounds = hourGlyph.inkBounds
                drawIntoCanvas { canvas ->
                    hourGlyph.paint.color = hourColor.toArgb()
                    canvas.nativeCanvas.drawText(
                        hours,
                        timeOffsetX + hourBoxWidthPx - hourBounds.right,
                        centerY - (hourBounds.top + hourBounds.bottom) / 2f,
                        hourGlyph.paint
                    )
                }

                val minuteBounds = minuteGlyph.inkBounds
                if (is24Hour) {
                    drawIntoCanvas { canvas ->
                        minuteGlyph.paint.color = minuteColor.toArgb()
                        canvas.nativeCanvas.drawText(
                            minutes,
                            timeOffsetX + minuteStartPx - minuteBounds.left,
                            centerY - (minuteBounds.top + minuteBounds.bottom) / 2f,
                            minuteGlyph.paint
                        )
                    }
                } else {
                    val stackTop = centerY - hourBounds.height() / 2f
                    drawIntoCanvas { canvas ->
                        minuteGlyph.paint.color = minuteColor.toArgb()
                        canvas.nativeCanvas.drawText(
                            minutes,
                            timeOffsetX + minuteStartPx - minuteBounds.left,
                            stackTop + minuteSlotHeightPx - minuteBounds.height() - minuteBounds.top,
                            minuteGlyph.paint
                        )
                    }

                    val pillTop = stackTop + minuteSlotHeightPx + stackGapPx
                    val pillRadius = minOf(with(density) { 16.dp.toPx() }, periodPillHeightPx / 2f)
                    drawRoundRect(
                        color = minuteColor.copy(alpha = 0.22f),
                        topLeft = Offset(timeOffsetX + minuteStartPx, pillTop),
                        size = Size(periodPillWidthPx, periodPillHeightPx),
                        cornerRadius = CornerRadius(pillRadius, pillRadius)
                    )
                    periodGlyph?.let { fittedPeriod ->
                        val periodBounds = fittedPeriod.inkBounds
                        drawIntoCanvas { canvas ->
                            fittedPeriod.paint.color = minuteColor.toArgb()
                            canvas.nativeCanvas.drawText(
                                period,
                                timeOffsetX + minuteStartPx +
                                    (periodPillWidthPx - periodBounds.width()) / 2f -
                                    periodBounds.left,
                                pillTop + (periodPillHeightPx - periodBounds.height()) / 2f -
                                    periodBounds.top,
                                fittedPeriod.paint
                            )
                        }
                    }
                }
            }

            if (showDate) {
                SupportingText(
                    text = dateText,
                    color = dateColor,
                    fontWidth = selectedFontWidth,
                    fontWeight = scaledWeight(600),
                    roundness = scaledRoundness,
                    maxFontSize = (72 * userScale * dateScale.coerceIn(0.6f, 1.4f)).sp,
                    modifier = Modifier
                        .width(renderedClockWidth)
                        .height(dateHeight)
                        .offset { IntOffset(0, supportingOffsetY) }
                )
            }

            if (!nextAlarmText.isNullOrEmpty()) {
                Row(
                    modifier = Modifier
                        .width(renderedClockWidth)
                        .height(alarmHeight)
                        .offset { IntOffset(0, alarmOffsetY) },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = rememberSymbolPainter("alarm"),
                        contentDescription = null,
                        tint = nextAlarmColor,
                        modifier = Modifier.size(alarmHeight * 0.32f)
                    )
                    Text(
                        text = nextAlarmText,
                        modifier = Modifier.padding(start = 4.dp),
                        color = nextAlarmColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        style = TextStyle(
                            fontFamily = feldmanFont(
                                weight = scaledWeight(600),
                                width = selectedFontWidth,
                                round = scaledRoundness
                            ),
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                            fontSize = (24 * userScale * dateScale.coerceIn(0.6f, 1.4f)).sp
                        )
                    )
                }
            }
        }
    }
}

private data class FittedClockGlyph(
    val paint: AndroidPaint,
    val inkBounds: AndroidRectF
)

/**
 * Picks the font width from the card's actual aspect ratio. Measuring representative wide
 * digits keeps the result stable as the displayed time changes while still using the font's
 * real variable-axis outlines instead of an approximate aspect-ratio mapping.
 */
/** Width/height of "88" on the font's real outlines at these variable-axis settings. */
private fun clockGlyphAspect(
    baseTypeface: Typeface,
    weight: Int,
    width: Float,
    roundness: Float
): Float {
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = baseTypeface
        textSize = 1_000f
        fontVariationSettings = "'wght' $weight, 'wdth' $width, 'ROND' $roundness, 'slnt' 0"
        fontFeatureSettings = "'pnum' 1, 'tnum' 0"
    }
    val path = AndroidPath()
    paint.getTextPath("88", 0, 2, 0f, 0f, path)
    val bounds = AndroidRectF().also { path.computeBounds(it, true) }
    return bounds.width() / bounds.height().coerceAtLeast(1f)
}

/**
 * How much of the time row the hour should take, from what the two halves really measure at the
 * chosen font width — the minute is drawn shorter on a 12-hour face, so it needs proportionally
 * less width.
 */
private fun clockHourWidthFraction(
    baseTypeface: Typeface,
    hourWeight: Int,
    minuteWeight: Int,
    width: Float,
    roundness: Float,
    is24Hour: Boolean
): Float {
    val hourNatural = clockGlyphAspect(baseTypeface, hourWeight, width, roundness)
    val minuteNatural = (if (is24Hour) 1f else 0.60f) *
        clockGlyphAspect(baseTypeface, minuteWeight, width, roundness)
    val total = (hourNatural + minuteNatural).coerceAtLeast(0.0001f)
    return (hourNatural / total).coerceIn(0.25f, 0.85f)
}

private fun automaticClockFontWidth(
    baseTypeface: Typeface,
    hourWeight: Int,
    minuteWeight: Int,
    roundness: Float,
    availableWidthPx: Float,
    availableHeightPx: Float,
    spacingPx: Float,
    is24Hour: Boolean
): Float {
    fun glyphAspect(weight: Int, width: Float): Float {
        val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = baseTypeface
            textSize = 1_000f
            fontVariationSettings = "'wght' $weight, 'wdth' $width, 'ROND' $roundness, 'slnt' 0"
            fontFeatureSettings = "'pnum' 1, 'tnum' 0"
        }
        val path = AndroidPath()
        paint.getTextPath("88", 0, 2, 0f, 0f, path)
        val bounds = AndroidRectF().also { path.computeBounds(it, true) }
        return bounds.width() / bounds.height().coerceAtLeast(1f)
    }

    val availableTimeWidth = (availableWidthPx - spacingPx).coerceAtLeast(1f)

    // Both halves are measured against the row as a whole. Requiring each to fit its own fixed
    // share meant the tighter one decided the font width while the looser one stayed part-empty,
    // so the digits never reached the sides however much room the card had.
    fun fitsAtFullHeight(width: Float): Boolean {
        val hourWidth = availableHeightPx * glyphAspect(hourWeight, width)
        val minuteHeight = availableHeightPx * if (is24Hour) 1f else 0.60f
        val minuteWidth = minuteHeight * glyphAspect(minuteWeight, width)
        return hourWidth + minuteWidth <= availableTimeWidth
    }

    var minimum = 25f
    var maximum = 151f
    if (!fitsAtFullHeight(minimum)) return minimum
    if (fitsAtFullHeight(maximum)) return maximum

    repeat(14) {
        val middle = (minimum + maximum) / 2f
        if (fitsAtFullHeight(middle)) minimum = middle else maximum = middle
    }
    return minimum
}

private fun fitClockGlyph(
    text: String,
    baseTypeface: Typeface,
    weight: Int,
    width: Float,
    roundness: Float,
    maxWidthPx: Float,
    maxHeightPx: Float
): FittedClockGlyph {
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = baseTypeface
        fontVariationSettings = "'wght' $weight, 'wdth' $width, 'ROND' $roundness, 'slnt' 0"
        fontFeatureSettings = "'pnum' 1, 'tnum' 0"
    }

    fun measure(fontSizePx: Float): AndroidRectF {
        paint.textSize = fontSizePx
        val path = AndroidPath()
        paint.getTextPath(text, 0, text.length, 0f, 0f, path)
        return AndroidRectF().also { bounds ->
            path.computeBounds(bounds, true)
        }
    }

    val targetWidth = maxWidthPx.coerceAtLeast(1f)
    val targetHeight = maxHeightPx.coerceAtLeast(1f)
    var low = 1f
    var high = 4096f
    repeat(18) {
        val middle = (low + high) / 2f
        val bounds = measure(middle)
        if (bounds.width() <= targetWidth && bounds.height() <= targetHeight) {
            low = middle
        } else {
            high = middle
        }
    }
    val inkBounds = measure(low)
    return FittedClockGlyph(paint, inkBounds)
}

@Composable
private fun SupportingText(
    text: String,
    color: Color,
    fontWidth: Float,
    fontWeight: Int,
    roundness: Float,
    maxFontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = text,
            modifier = Modifier
                .fillMaxWidth(),
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            textAlign = TextAlign.Center,
            style = TextStyle(
                fontFamily = feldmanFont(weight = fontWeight, width = fontWidth, round = roundness),
                platformStyle = PlatformTextStyle(includeFontPadding = false)
            ),
            autoSize = TextAutoSize.StepBased(8.sp, maxFontSize, 1.sp)
        )
    }
}

@Composable
private fun AnalogClockFace(
    time: LocalTime,
    hourColor: Color,
    minuteColor: Color,
    secondColor: Color,
    dateText: String,
    dateColor: Color,
    showDate: Boolean,
    nextAlarmText: String?,
    nextAlarmColor: Color,
    showSeconds: Boolean,
    clockWeight: Float,
    clockWidth: Float,
    clockRoundness: Float,
    dateScale: Float,
    userScale: Float,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier.fillMaxSize().padding(2.dp), contentAlignment = Alignment.Center) {
        val hasSupportingInfo = showDate || !nextAlarmText.isNullOrEmpty()
        val dialSize = minOf(maxWidth * 0.96f, maxHeight * if (hasSupportingInfo) 0.80f else 0.96f) *
            userScale.coerceIn(0.5f, 1.15f)
        val selectedFontWidth = (clockWidth * 100f).coerceIn(25f, 151f)
        val scaledRoundness = (100f * clockRoundness.coerceIn(0f, 2f)).coerceIn(0f, 200f)
        val supportingSize = (18f * userScale * dateScale.coerceIn(0.6f, 1.4f)).coerceAtLeast(10f)

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AnalogDial(
                time = time,
                hourColor = hourColor,
                minuteColor = minuteColor,
                secondColor = secondColor,
                showSeconds = showSeconds,
                weightScale = clockWeight,
                modifier = Modifier.size(dialSize)
            )
            if (showDate) {
                Text(
                    text = dateText,
                    color = dateColor,
                    fontSize = supportingSize.sp,
                    maxLines = 1,
                    style = TextStyle(
                        fontFamily = feldmanFont(
                            weight = (550 * clockWeight).roundToInt().coerceIn(100, 900),
                            width = selectedFontWidth,
                            round = scaledRoundness
                        ),
                        platformStyle = PlatformTextStyle(includeFontPadding = false)
                    )
                )
            }
            if (!nextAlarmText.isNullOrEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = rememberSymbolPainter("alarm"),
                        contentDescription = null,
                        tint = nextAlarmColor,
                        modifier = Modifier.size((supportingSize * 0.85f).dp)
                    )
                    Text(
                        text = nextAlarmText,
                        color = nextAlarmColor,
                        fontSize = (supportingSize * 0.85f).sp,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 4.dp),
                        style = TextStyle(
                            fontFamily = feldmanFont(
                                weight = (550 * clockWeight).roundToInt().coerceIn(100, 900),
                                width = selectedFontWidth,
                                round = scaledRoundness
                            ),
                            platformStyle = PlatformTextStyle(includeFontPadding = false)
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberSmoothSecondOfMinute(time: LocalTime): Float {
    if (LocalInspectionMode.current) return time.second.toFloat()
    var baseSecond by remember { mutableIntStateOf(time.second) }
    var msFraction by remember { mutableFloatStateOf(0f) }
    var lastMs by remember { mutableIntStateOf(0) }

    LaunchedEffect(time.hour, time.minute, time.second) {
        val diff = ((time.second - baseSecond + 60) % 60)
        if (diff != 0 && diff != 1 && diff != 59) baseSecond = time.second
    }
    LaunchedEffect(Unit) {
        val offset = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        fun wallMs() = ((SystemClock.elapsedRealtime() + offset) % 1000L).toInt()
        lastMs = wallMs()
        while (true) {
            kotlinx.coroutines.android.awaitFrame()
            val ms = wallMs()
            if (ms < lastMs) baseSecond = (baseSecond + 1) % 60
            lastMs = ms
            msFraction = ms / 1000f
        }
    }
    return baseSecond + msFraction
}

private fun dialBlobPath(center: Offset, faceRadius: Float): android.graphics.Path {
    val polygon = RoundedPolygon.star(
        numVerticesPerRadius = 12,
        radius = faceRadius,
        innerRadius = faceRadius * 0.93f,
        rounding = CornerRounding(faceRadius * 0.28f, smoothing = 0.6f),
        innerRounding = CornerRounding(faceRadius * 0.20f, smoothing = 0.6f),
        centerX = center.x,
        centerY = center.y
    )
    return polygon.toPath().apply {
        transform(android.graphics.Matrix().apply { setRotate(-90f, center.x, center.y) })
    }
}

@Composable
private fun AnalogDial(
    time: LocalTime,
    hourColor: Color,
    minuteColor: Color,
    secondColor: Color,
    showSeconds: Boolean,
    weightScale: Float,
    modifier: Modifier
) {
    val smoothSecond = rememberSmoothSecondOfMinute(time)
    val faceColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Canvas(modifier) {
        val radius = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        val faceRadius = radius * 0.88f
        fun pointAt(angleDegrees: Float, length: Float): Offset {
            val radians = ((angleDegrees - 90f) * PI / 180f).toFloat()
            return Offset(center.x + cos(radians) * length, center.y + sin(radians) * length)
        }

        val blobPath = dialBlobPath(center, faceRadius)
        drawIntoCanvas { canvas ->
            val fill = AndroidPaint().apply {
                isAntiAlias = true
                style = AndroidPaint.Style.FILL
                color = faceColor.toArgb()
                setShadowLayer(radius * 0.05f, 0f, radius * 0.02f, Color.Black.copy(alpha = 0.25f).toArgb())
            }
            canvas.nativeCanvas.drawPath(blobPath, fill)
            fill.clearShadowLayer()
            canvas.nativeCanvas.drawPath(blobPath, fill)
        }

        val secondAngle = smoothSecond / 60f * 360f
        val minuteAngle = (time.minute + smoothSecond / 60f) / 60f * 360f
        val hourAngle = ((time.hour % 12) + time.minute / 60f + smoothSecond / 3600f) / 12f * 360f
        val stroke = faceRadius * 0.075f * weightScale.coerceIn(0.7f, 1.3f)
        drawClockHand(center, pointAt(hourAngle, faceRadius * 0.40f), hourColor, stroke)
        drawClockHand(center, pointAt(minuteAngle, faceRadius * 0.60f), minuteColor, stroke)
        if (showSeconds) {
            drawCircle(secondColor, radius = stroke * 0.48f, center = pointAt(secondAngle, faceRadius * 0.82f))
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawClockHand(
    start: Offset,
    end: Offset,
    color: Color,
    stroke: Float
) {
    drawIntoCanvas { canvas ->
        val paint = AndroidPaint().apply {
            isAntiAlias = true
            style = AndroidPaint.Style.STROKE
            this.color = color.toArgb()
            strokeWidth = stroke
            strokeCap = AndroidPaint.Cap.ROUND
            setShadowLayer(stroke * 0.5f, 0f, stroke * 0.16f, Color.Black.copy(alpha = 0.24f).toArgb())
        }
        canvas.nativeCanvas.drawLine(start.x, start.y, end.x, end.y, paint)
    }
}
