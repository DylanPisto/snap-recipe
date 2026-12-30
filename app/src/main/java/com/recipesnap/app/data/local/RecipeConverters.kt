package com.recipesnap.app.data.local

import androidx.room.TypeConverter
import com.recipesnap.app.data.model.Ingredient
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class RecipeConverters {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @TypeConverter
    fun fromIngredients(ingredients: List<Ingredient>): String {
        return json.encodeToString(ingredients)
    }

    @TypeConverter
    fun toIngredients(encoded: String): List<Ingredient> {
        if (encoded.isBlank()) return emptyList()
        return json.decodeFromString(encoded)
    }

    @TypeConverter
    fun fromSteps(steps: List<String>): String {
        return json.encodeToString(steps)
    }

    @TypeConverter
    fun toSteps(encoded: String): List<String> {
        if (encoded.isBlank()) return emptyList()
        return json.decodeFromString(encoded)
    }
}
