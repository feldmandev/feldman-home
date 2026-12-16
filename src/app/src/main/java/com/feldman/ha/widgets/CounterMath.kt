package com.feldman.ha.widgets

import android.content.Context
import com.feldman.ha.api.HaUnits
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Shared +/- logic for counter rows (thermostat target, humidifier target), used by both the
 * in-app card and the home-screen widget so they always agree.
 *
 * Values are decimals: a Celsius thermostat usually steps by 0.5, a Fahrenheit one by 1, and
 * the entity's own `target_temp_step` wins over both. The old integer-only counter rounded
 * 22.5 down and, when an entity reported no target (thermostat off, or a heat/cool range),
 * read the value as 0, which disabled "-" and made "+" jump to the minimum.
 */
object CounterMath {
    /** A counter value read from an entity: either one target or a low/high range. */
    data class Reading(val value: Double?, val low: Double?, val high: Double?) {
        val isRange: Boolean get() = value == null && low != null && high != null
    }

    fun isTemperatureRow(rowId: String): Boolean = rowId != "target_humidity"

    fun read(rowId: String, attr: (String) -> Double?): Reading =
        if (isTemperatureRow(rowId)) {
            Reading(attr(rowId), attr("target_temp_low"), attr("target_temp_high"))
        } else {
            Reading(attr(rowId), null, null)
        }

    fun step(context: Context, rowId: String, specStep: Int, attr: (String) -> Double?): Double {
        if (!isTemperatureRow(rowId)) return attr("target_humidity_step")?.takeIf { it > 0.0 } ?: specStep.toDouble().coerceAtLeast(1.0)
        return attr("target_temp_step")?.takeIf { it > 0.0 } ?: HaUnits.defaultTemperatureStep(context)
    }

    fun min(rowId: String, specMin: Int, attr: (String) -> Double?): Double =
        attr(if (isTemperatureRow(rowId)) "min_temp" else "min_humidity") ?: attr("min") ?: specMin.toDouble()

    fun max(rowId: String, specMax: Int, attr: (String) -> Double?): Double =
        attr(if (isTemperatureRow(rowId)) "max_temp" else "max_humidity") ?: attr("max") ?: specMax.toDouble()

    /** Moves [from] one [step] in [direction] (+1 / -1), snapped to the step grid and clamped. */
    fun next(from: Double, direction: Int, step: Double, min: Double, max: Double): Double {
        val raw = from + direction * step
        val snapped = (raw / step).roundToLong() * step
        return snapped.coerceIn(min, max)
    }

    /** Where to start when the entity reports no target: its current reading, else the midpoint. */
    fun startingPoint(attr: (String) -> Double?, min: Double, max: Double): Double =
        attr("current_temperature") ?: ((min + max) / 2.0)

    fun format(value: Double): String {
        val rounded = (value * 10.0).roundToLong() / 10.0
        return if (abs(rounded - rounded.roundToLong()) < 1e-9) {
            rounded.roundToLong().toString()
        } else {
            rounded.toString()
        }
    }

    /** A JSON-friendly number: whole values go as integers, which every integration accepts. */
    fun serviceNumber(value: Double): Number {
        val rounded = (value * 10.0).roundToLong() / 10.0
        return if (abs(rounded - rounded.roundToLong()) < 1e-9) rounded.roundToLong().toInt() else rounded
    }

    fun parse(raw: Any?): Double? = when (raw) {
        null -> null
        is Number -> raw.toDouble()
        is String -> raw.trim().toDoubleOrNull()
        else -> raw.toString().trim().toDoubleOrNull()
    }

    fun sameValue(a: String?, b: String?): Boolean {
        if (a == b) return true
        val x = a?.toDoubleOrNull() ?: return false
        val y = b?.toDoubleOrNull() ?: return false
        return abs(x - y) < 0.05
    }
}
