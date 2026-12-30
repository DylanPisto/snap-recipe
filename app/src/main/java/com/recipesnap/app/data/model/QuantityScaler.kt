package com.recipesnap.app.data.model

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object QuantityScaler {
    private val UNICODE_FRACTIONS = mapOf(
        '¼' to "1/4",
        '½' to "1/2",
        '¾' to "3/4",
        '⅐' to "1/7",
        '⅑' to "1/9",
        '⅒' to "1/10",
        '⅓' to "1/3",
        '⅔' to "2/3",
        '⅕' to "1/5",
        '⅖' to "2/5",
        '⅗' to "3/5",
        '⅘' to "4/5",
        '⅙' to "1/6",
        '⅚' to "5/6",
        '⅛' to "1/8",
        '⅜' to "3/8",
        '⅝' to "5/8",
        '⅞' to "7/8"
    )

    private val COMMON_FRACTIONS = listOf(
        0.125 to "1/8",
        1.0 / 6.0 to "1/6",
        0.2 to "1/5",
        0.25 to "1/4",
        1.0 / 3.0 to "1/3",
        0.375 to "3/8",
        0.4 to "2/5",
        0.5 to "1/2",
        0.6 to "3/5",
        0.625 to "5/8",
        2.0 / 3.0 to "2/3",
        0.75 to "3/4",
        0.8 to "4/5",
        5.0 / 6.0 to "5/6",
        0.875 to "7/8"
    )

    private const val NUMBER_PATTERN = """(?:\d+\s+\d+/\d+|\d+/\d+|\d+(?:\.\d+)?)"""

    private val LEADING_RANGE_REGEX = Regex(
        """^(\s*)($NUMBER_PATTERN)(\s*(?:-|–|—|\bto\b)\s*)($NUMBER_PATTERN)(.*)$""",
        RegexOption.IGNORE_CASE
    )

    private val LEADING_NUMBER_REGEX = Regex(
        """^(\s*)($NUMBER_PATTERN)(.*)$"""
    )

    private val METRIC_UNIT_PREFIX_RE = Regex(
        """^\s*(?:mg|g|grams?|kg|kilograms?|ml|millilit(?:re|er)s?|l|lit(?:re|er)s?|mm|cm)(?:\b|\.)""",
        RegexOption.IGNORE_CASE
    )

    val SCALE_STOPS: List<Double> = listOf(
        0.25, 0.5, 0.75, 1.0, 1.5, 2.0, 2.5, 3.0,
        4.0, 5.0, 6.0, 7.0, 8.0, 9.0, 10.0, 11.0, 12.0, 13.0, 14.0, 15.0
    )

    val QUICK_PRESETS: List<Double> = listOf(0.25, 0.5, 0.75, 1.0, 1.5, 2.0, 3.0)

    fun isDefaultScale(multiplier: Double): Boolean = abs(multiplier - 1.0) < 1e-6

    fun formatMultiplier(multiplier: Double): String {
        return when {
            abs(multiplier - 0.25) < 0.005 -> "¼x"
            abs(multiplier - 0.5) < 0.005 -> "½x"
            abs(multiplier - 0.75) < 0.005 -> "¾x"
            abs(multiplier - multiplier.roundToInt()) < 0.001 -> "${multiplier.roundToInt()}x"
            else -> "${formatDecimal(multiplier)}x"
        }
    }

    fun nearestStopIndex(multiplier: Double): Int {
        var bestIdx = 0
        var bestDist = Double.MAX_VALUE
        SCALE_STOPS.forEachIndexed { idx, stop ->
            val d = abs(stop - multiplier)
            if (d < bestDist) {
                bestDist = d
                bestIdx = idx
            }
        }
        return bestIdx
    }

    fun scaleQuantity(quantity: String, multiplier: Int): String =
        scaleQuantity(quantity, multiplier.toDouble())

    fun scaleQuantity(quantity: String, multiplier: Double): String {
        if (multiplier <= 0.0 || isDefaultScale(multiplier) || quantity.isBlank()) {
            return quantity
        }
        val normalized = normalizeUnicodeFractions(quantity)
        LEADING_RANGE_REGEX.matchEntire(normalized)?.let { match ->
            val prefix = match.groupValues[1]
            val first = parseNumber(match.groupValues[2])
            val separator = match.groupValues[3]
            val second = parseNumber(match.groupValues[4])
            val suffix = match.groupValues[5]
            if (first != null && second != null) {
                val preferDecimal = METRIC_UNIT_PREFIX_RE.containsMatchIn(suffix)
                val scaledFirst = formatAmount(first * multiplier, preferDecimal)
                val scaledSecond = formatAmount(second * multiplier, preferDecimal)
                return "$prefix$scaledFirst$separator$scaledSecond$suffix"
            }
        }
        LEADING_NUMBER_REGEX.matchEntire(normalized)?.let { match ->
            val prefix = match.groupValues[1]
            val amount = parseNumber(match.groupValues[2])
            val suffix = match.groupValues[3]
            if (amount != null) {
                val preferDecimal = METRIC_UNIT_PREFIX_RE.containsMatchIn(suffix)
                return "$prefix${formatAmount(amount * multiplier, preferDecimal)}$suffix"
            }
        }
        return quantity
    }

    fun scaleIngredient(ingredient: Ingredient, multiplier: Int): Ingredient =
        scaleIngredient(ingredient, multiplier.toDouble())

    fun scaleIngredient(ingredient: Ingredient, multiplier: Double): Ingredient {
        if (multiplier <= 0.0 || isDefaultScale(multiplier)) {
            return ingredient
        }
        return if (ingredient.quantity.isBlank()) {
            ingredient.copy(name = scaleQuantity(ingredient.name, multiplier))
        } else {
            ingredient.copy(quantity = scaleQuantity(ingredient.quantity, multiplier))
        }
    }

    internal fun normalizeUnicodeFractions(input: String): String {
        val sb = StringBuilder(input.length + 4)
        for (i in input.indices) {
            val ch = input[i]
            val replacement = UNICODE_FRACTIONS[ch]
            if (replacement != null) {
                if (sb.isNotEmpty() && sb.last().isDigit()) {
                    sb.append(' ')
                }
                sb.append(replacement)
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    internal fun parseNumber(token: String): Double? {
        val trimmed = token.trim()
        val parts = trimmed.split(Regex("""\s+"""))
        return when (parts.size) {
            1 -> if (trimmed.contains('/')) parseFraction(trimmed) else trimmed.toDoubleOrNull()
            2 -> {
                val whole = parts[0].toDoubleOrNull() ?: return null
                val frac = parseFraction(parts[1]) ?: return null
                whole + frac
            }
            else -> null
        }
    }

    private fun parseFraction(token: String): Double? {
        val split = token.split('/')
        if (split.size != 2) return null
        val num = split[0].toDoubleOrNull() ?: return null
        val den = split[1].toDoubleOrNull()?.takeIf { it != 0.0 } ?: return null
        return num / den
    }

    internal fun formatAmount(value: Double, preferDecimal: Boolean = false): String {
        val roundedInt = value.roundToInt()
        if (abs(value - roundedInt) < 0.001) {
            return roundedInt.toString()
        }
        if (!preferDecimal) {
            val whole = value.toInt()
            val fractional = value - whole
            for ((target, label) in COMMON_FRACTIONS) {
                if (abs(fractional - target) < 0.015) {
                    return if (whole > 0) "$whole $label" else label
                }
            }
        }
        return formatDecimal(value)
    }

    private fun formatDecimal(value: Double): String {
        return String.format(Locale.US, "%.2f", value)
            .trimEnd('0')
            .trimEnd('.')
    }
}
