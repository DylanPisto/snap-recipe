package com.recipesnap.app.data.model

import com.recipesnap.app.data.local.MeasurementSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuantityScalerTest {

    @Test
    fun halvesAndQuartersMetricQuantitiesWithCleanDecimals() {
        assertEquals("250g", QuantityScaler.scaleQuantity("500g", 0.5))
        assertEquals("125g", QuantityScaler.scaleQuantity("500g", 0.25))
        assertEquals("12.5g", QuantityScaler.scaleQuantity("25g", 0.5))
        assertEquals("0.5 g", QuantityScaler.scaleQuantity("1 g", 0.5))
        assertEquals("375ml", QuantityScaler.scaleQuantity("250ml", 1.5))
        assertEquals("1-2 g", QuantityScaler.scaleQuantity("2-4 g", 0.5))
    }

    @Test
    fun scalesImperialAndCountQuantitiesWithCulinaryFractions() {
        assertEquals("1/2 cup", QuantityScaler.scaleQuantity("1 cup", 0.5))
        assertEquals("3/4 cups", QuantityScaler.scaleQuantity("1 1/2 cups", 0.5))
        assertEquals("1/4 tsp", QuantityScaler.scaleQuantity("½ tsp", 0.5))
        assertEquals("1 1/2 eggs", QuantityScaler.scaleQuantity("3 eggs", 0.5))
        assertEquals("3/4 cup", QuantityScaler.scaleQuantity("1 cup", 0.75))
        assertEquals("2 1/4 cups", QuantityScaler.scaleQuantity("1 1/2 cups", 1.5))
    }

    @Test
    fun defaultScaleAndNonPositiveReturnsUnchanged() {
        assertEquals("250g", QuantityScaler.scaleQuantity("250g", 1.0))
        assertEquals("250g", QuantityScaler.scaleQuantity("250g", 0.0))
        assertTrue(QuantityScaler.isDefaultScale(1.0))
        assertFalse(QuantityScaler.isDefaultScale(0.5))
        assertFalse(QuantityScaler.isDefaultScale(1.5))
    }

    @Test
    fun formatsMultiplierBadgesCleanly() {
        assertEquals("¼x", QuantityScaler.formatMultiplier(0.25))
        assertEquals("½x", QuantityScaler.formatMultiplier(0.5))
        assertEquals("¾x", QuantityScaler.formatMultiplier(0.75))
        assertEquals("1x", QuantityScaler.formatMultiplier(1.0))
        assertEquals("1.5x", QuantityScaler.formatMultiplier(1.5))
        assertEquals("2x", QuantityScaler.formatMultiplier(2.0))
        assertEquals("15x", QuantityScaler.formatMultiplier(15.0))
    }

    @Test
    fun unitConverterCombinesFractionalScalingAndConversion() {
        val ing = Ingredient(quantity = "1 cup", name = "milk")
        val halvedMetric = UnitConverter.formatIngredient(ing, 0.5, MeasurementSystem.METRIC)
        assertEquals("120 ml", halvedMetric.quantity)
        assertEquals("milk", halvedMetric.name)
    }
}
