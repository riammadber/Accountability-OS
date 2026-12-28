package com.accountabilityos.domain.usecase

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.round

object DecimalInputHelper {

    fun normalizeDigits(raw: String): String =
        raw.map { ch ->
            when (ch) {
                in '০'..'৯' -> ('0'.code + (ch.code - '০'.code)).toChar()
                else -> ch
            }
        }.joinToString("")

    fun sanitizeWholeNumberInput(
        raw: String,
        maxLength: Int = 10
    ): String = normalizeDigits(raw).filter { it in '0'..'9' }.take(maxLength)

    fun sanitizeDecimalInput(
        raw: String,
        maxDecimals: Int = 2,
        maxLength: Int = 9
    ): String {
        val normalized = normalizeDigits(raw)
        val out = StringBuilder()
        var hasDot = false
        var decimalsCount = 0

        for (ch in normalized) {
            when {
                ch in '0'..'9' -> {
                    if (hasDot) {
                        if (decimalsCount < maxDecimals) {
                            out.append(ch)
                            decimalsCount++
                        }
                    } else {
                        out.append(ch)
                    }
                }
                (ch == '.' || ch == ',') && !hasDot -> {
                    hasDot = true
                    out.append('.')
                }
            }
            if (out.length >= maxLength) break
        }
        return out.toString()
    }

    fun parseDecimalOrNull(raw: String): Double? {
        val trimmed = raw.trim()
        if (trimmed.startsWith("-")) return null
        val cleaned = sanitizeDecimalInput(trimmed, maxDecimals = 2, maxLength = 12)
        if (cleaned.isEmpty() || cleaned == ".") return null
        val candidate = if (cleaned.startsWith(".")) "0$cleaned" else cleaned
        return candidate.toDoubleOrNull()?.let { roundTo2(it) }
    }

    fun roundTo1(value: Double): Double = round(value * 10.0) / 10.0

    fun roundTo2(value: Double): Double = round(value * 100.0) / 100.0

    fun toScaled100(value: Double): Long = round(value * 100.0).toLong()

    fun fromScaled100(scaled: Long): Double = scaled.toDouble() / 100.0

    fun formatPercentOneDecimal(percent: Double): String {
        val rounded = roundTo1(percent).coerceIn(0.0, 999.0)
        return if (kotlin.math.abs(rounded - rounded.toInt().toDouble()) < 0.05) {
            "${rounded.toInt()}%"
        } else {
            String.format(Locale.US, "%.1f%%", rounded)
        }
    }

    fun formatDurationHm(totalMinutes: Int, isBangla: Boolean): String {
        val safe = totalMinutes.coerceAtLeast(0)
        val hours = safe / 60
        val mins = safe % 60
        return if (isBangla) {
            val hStr = if (hours > 0) "${GoalTimelineCalculator().toBanglaDigits(hours)} ঘণ্টা" else ""
            val mStr = if (mins > 0) "${GoalTimelineCalculator().toBanglaDigits(mins)} মিঃ" else ""
            when {
                hours > 0 && mins > 0 -> "$hStr $mStr"
                hours > 0 -> hStr
                mins > 0 -> mStr
                else -> "০ মিঃ"
            }
        } else {
            when {
                hours > 0 && mins > 0 -> "${hours}h ${mins}m"
                hours > 0 -> "${hours}h"
                mins > 0 -> "${mins}m"
                else -> "0m"
            }
        }
    }

    fun formatGoalNumber(value: Double): String {
        val scaled = toScaled100(value)
        val clean = fromScaled100(scaled)
        val formatter = NumberFormat.getNumberInstance(Locale.US).apply {
            isGroupingUsed = true
            minimumFractionDigits = 0
            maximumFractionDigits = 2
        }
        return formatter.format(clean)
    }

    fun formatEditableNumber(value: Double): String {
        val scaled = toScaled100(value)
        val clean = fromScaled100(scaled)
        val formatter = NumberFormat.getNumberInstance(Locale.US).apply {
            isGroupingUsed = false
            minimumFractionDigits = 0
            maximumFractionDigits = 2
        }
        return formatter.format(clean)
    }
}
