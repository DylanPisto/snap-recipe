package com.recipesnap.app.data.model

import com.recipesnap.app.data.local.MeasurementSystem
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object UnitConverter {
    private const val NUMBER_PATTERN = """(?:\d+\s+\d+/\d+|\d+/\d+|\d+(?:\.\d+)?)"""

    private val SINGLE_UNIT_REGEX = Regex(
        """^\s*($NUMBER_PATTERN)\s*(fl\.?\s*oz|fluid\s+ounces?|grams?|g|kg|kilograms?|ml|millilit(?:re|er)s?|l|lit(?:re|er)s?|oz|ounces?|lbs?|pounds?|cups?|pints?|pt|quarts?|qt|inches?|in|cm)\.?(\b.*)?$""",
        RegexOption.IGNORE_CASE
    )

    private val CELSIUS_REGEX = Regex(
        """(\d{2,3})\s*°?\s*(?:°\s*C|C\b|degrees?\s*C\b)""",
        RegexOption.IGNORE_CASE
    )

    private val FAHRENHEIT_REGEX = Regex(
        """(\d{2,3})\s*°?\s*(?:°\s*F|F\b|degrees?\s*F\b)""",
        RegexOption.IGNORE_CASE
    )

    fun formatIngredient(
        ingredient: Ingredient,
        multiplier: Int,
        system: MeasurementSystem
    ): Ingredient = formatIngredient(ingredient, multiplier.toDouble(), system)

    fun formatIngredient(
        ingredient: Ingredient,
        multiplier: Double,
        system: MeasurementSystem
    ): Ingredient {
        val scaled = QuantityScaler.scaleIngredient(ingredient, multiplier)
        return if (scaled.quantity.isNotBlank()) {
            scaled.copy(quantity = convertQuantity(scaled.quantity, system))
        } else {
            scaled
        }
    }

    fun convertQuantity(quantity: String, system: MeasurementSystem): String {
        if (quantity.isBlank()) return quantity
        val normalized = QuantityScaler.normalizeUnicodeFractions(quantity).trim()
        val match = SINGLE_UNIT_REGEX.matchEntire(normalized) ?: return quantity
        val amount = QuantityScaler.parseNumber(match.groupValues[1]) ?: return quantity
        val rawUnit = match.groupValues[2]
            .lowercase(Locale.US)
            .replace(Regex("""\s+"""), " ")
            .trim()
        val suffix = match.groupValues[3]

        val converted = when (system) {
            MeasurementSystem.METRIC -> toMetric(amount, rawUnit)
            MeasurementSystem.IMPERIAL -> toImperial(amount, rawUnit)
        } ?: return quantity

        return converted + suffix
    }

    fun convertTemperaturesInText(text: String, system: MeasurementSystem): String {
        if (text.isBlank()) return text
        return when (system) {
            MeasurementSystem.METRIC -> FAHRENHEIT_REGEX.replace(text) { m ->
                val f = m.groupValues[1].toDoubleOrNull() ?: return@replace m.value
                if (f < 80.0 || f > 600.0) return@replace m.value
                val c = ((((f - 32.0) * 5.0) / 9.0) / 5.0).roundToInt() * 5
                "${c}°C"
            }
            MeasurementSystem.IMPERIAL -> CELSIUS_REGEX.replace(text) { m ->
                val c = m.groupValues[1].toDoubleOrNull() ?: return@replace m.value
                if (c < 30.0 || c > 320.0) return@replace m.value
                val f = ((((9.0 * c) / 5.0) + 32.0) / 5.0).roundToInt() * 5
                "${f}°F"
            }
        }
    }

    private fun toMetric(amount: Double, unit: String): String? {
        return when (unit) {
            "oz", "ounce", "ounces" -> formatMetricMass(amount * 28.3495)
            "lb", "lbs", "pound", "pounds" -> formatMetricMass(amount * 453.592)
            "fl oz", "fl. oz", "fluid ounce", "fluid ounces" -> formatMetricVolume(amount * 29.5735)
            "cup", "cups" -> formatMetricVolume(amount * 240.0)
            "pt", "pint", "pints" -> formatMetricVolume(amount * 473.176)
            "qt", "quart", "quarts" -> formatMetricVolume(amount * 946.353)
            "in", "inch", "inches" -> "${formatCleanDecimal(amount * 2.54)} cm"
            else -> null
        }
    }

    private fun toImperial(amount: Double, unit: String): String? {
        return when (unit) {
            "g", "gram", "grams" -> formatImperialMass(amount)
            "kg", "kilogram", "kilograms" -> formatImperialMass(amount * 1000.0)
            "ml", "milliliter", "milliliters", "millilitre", "millilitres" -> formatImperialVolume(amount)
            "l", "liter", "liters", "litre", "litres" -> formatImperialVolume(amount * 1000.0)
            "cm" -> "${formatCleanDecimal(amount / 2.54)} in"
            else -> null
        }
    }

    private fun formatMetricMass(grams: Double): String {
        if (grams >= 1000.0) {
            val kg = grams / 1000.0
            return "${formatCleanDecimal(kg)} kg"
        }
        val rounded = if (grams >= 20.0) {
            (grams / 5.0).roundToInt() * 5
        } else {
            grams.roundToInt().coerceAtLeast(1)
        }
        return "$rounded g"
    }

    private fun formatMetricVolume(ml: Double): String {
        if (ml >= 1000.0) {
            val liters = ml / 1000.0
            return "${formatCleanDecimal(liters)} l"
        }
        val rounded = if (ml >= 20.0) {
            (ml / 5.0).roundToInt() * 5
        } else {
            ml.roundToInt().coerceAtLeast(1)
        }
        return "$rounded ml"
    }

    private fun formatImperialMass(grams: Double): String {
        if (grams >= 453.592) {
            val lbs = grams / 453.592
            return "${formatCleanDecimal(lbs)} lb"
        }
        val oz = grams / 28.3495
        return "${formatCleanDecimal(oz)} oz"
    }

    private fun formatImperialVolume(ml: Double): String {
        val cups = ml / 240.0
        if (ml >= 55.0) {
            val quarterCups = (cups * 4.0).roundToInt()
            val snappedCups = quarterCups / 4.0
            if (abs(cups - snappedCups) < 0.08 && quarterCups > 0) {
                val label = QuantityScaler.formatAmount(snappedCups)
                val unit = if (snappedCups <= 1.0) "cup" else "cups"
                return "$label $unit"
            }
            if (cups >= 1.0) {
                return "${formatCleanDecimal(cups)} cups"
            }
        }
        val flOz = ml / 29.5735
        return "${formatCleanDecimal(flOz)} fl oz"
    }

    private fun formatCleanDecimal(value: Double): String {
        val rounded = (value * 10.0).roundToInt() / 10.0
        if (abs(rounded - rounded.roundToInt()) < 1.0E-4) {
            return rounded.roundToInt().toString()
        }
        return String.format(Locale.US, "%.1f", rounded)
    }
}
