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

    fun scaleQuantity(quantity: String, multiplier: Int): String {
        if (multiplier <= 1 || quantity.isBlank()) {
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
                return "$prefix${formatAmount(first * multiplier)}$separator${formatAmount(second * multiplier)}$suffix"
            }
        }
        LEADING_NUMBER_REGEX.matchEntire(normalized)?.let { match ->
            val prefix = match.groupValues[1]
            val amount = parseNumber(match.groupValues[2])
            val suffix = match.groupValues[3]
            if (amount != null) {
                return "$prefix${formatAmount(amount * multiplier)}$suffix"
            }
        }
        return quantity
    }

    fun scaleIngredient(ingredient: Ingredient, multiplier: Int): Ingredient {
        if (multiplier <= 1) {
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

    internal fun formatAmount(value: Double): String {
        val roundedInt = value.roundToInt()
        if (abs(value - roundedInt) < 0.001) {
            return roundedInt.toString()
        }
        val whole = value.toInt()
        val fractional = value - whole
        for ((target, label) in COMMON_FRACTIONS) {
            if (abs(fractional - target) < 0.015) {
                return if (whole > 0) "$whole $label" else label
            }
        }
        return String.format(Locale.US, "%.2f", value)
            .trimEnd('0')
            .trimEnd('.')
    }
}
