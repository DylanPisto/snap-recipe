package com.recipesnap.app.data.model

import kotlinx.serialization.Serializable

@Serializable
data class Ingredient(
    val quantity: String = "",
    val name: String = ""
) {
    fun displayLine(): String {
        return listOf(quantity.trim(), name.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
    }
}

data class Recipe(
    val id: Long = 0L,
    val title: String,
    val description: String = "",
    val servings: String = "",
    val prepTimeMinutes: Int? = null,
    val cookTimeMinutes: Int? = null,
    val category: String = "",
    val ingredients: List<Ingredient> = emptyList(),
    val steps: List<String> = emptyList(),
    val notes: String = "",
    val sourceImagePath: String? = null,
    val isFavorite: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val totalTimeMinutes: Int?
        get() = when {
            prepTimeMinutes != null && cookTimeMinutes != null -> prepTimeMinutes + cookTimeMinutes
            prepTimeMinutes != null -> prepTimeMinutes
            cookTimeMinutes != null -> cookTimeMinutes
            else -> null
        }
}

data class RecipeDraft(
    val editingRecipeId: Long? = null,
    val title: String = "",
    val description: String = "",
    val servings: String = "",
    val prepTimeMinutes: String = "",
    val cookTimeMinutes: String = "",
    val category: String = "",
    val ingredients: List<Ingredient> = emptyList(),
    val steps: List<String> = emptyList(),
    val notes: String = "",
    val sourceImagePath: String? = null,
    val isFavorite: Boolean = false
) {
    fun toRecipe(
        nowMillis: Long = System.currentTimeMillis(),
        createdAtMillis: Long = nowMillis
    ): Recipe {
        val cleanIngredients = ingredients
            .map { Ingredient(quantity = it.quantity.trim(), name = it.name.trim()) }
            .filter { it.name.isNotEmpty() || it.quantity.isNotEmpty() }
        val cleanSteps = steps
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return Recipe(
            id = editingRecipeId ?: 0L,
            title = title.trim().ifEmpty { "Untitled Recipe" },
            description = description.trim(),
            servings = servings.trim(),
            prepTimeMinutes = prepTimeMinutes.trim().toIntOrNull()?.takeIf { it >= 0 },
            cookTimeMinutes = cookTimeMinutes.trim().toIntOrNull()?.takeIf { it >= 0 },
            category = category.trim(),
            ingredients = cleanIngredients,
            steps = cleanSteps,
            notes = notes.trim(),
            sourceImagePath = sourceImagePath,
            isFavorite = isFavorite,
            createdAtMillis = createdAtMillis,
            updatedAtMillis = nowMillis
        )
    }

    companion object {
        fun fromRecipe(recipe: Recipe): RecipeDraft {
            return RecipeDraft(
                editingRecipeId = recipe.id,
                title = recipe.title,
                description = recipe.description,
                servings = recipe.servings,
                prepTimeMinutes = recipe.prepTimeMinutes?.toString().orEmpty(),
                cookTimeMinutes = recipe.cookTimeMinutes?.toString().orEmpty(),
                category = recipe.category,
                ingredients = recipe.ingredients,
                steps = recipe.steps,
                notes = recipe.notes,
                sourceImagePath = recipe.sourceImagePath,
                isFavorite = recipe.isFavorite
            )
        }
    }
}

data class RecipeGroup(
    val name: String,
    val count: Int,
    val coverImagePath: String?,
    val isUncategorized: Boolean = false
)
