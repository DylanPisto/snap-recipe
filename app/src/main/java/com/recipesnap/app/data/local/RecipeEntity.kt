package com.recipesnap.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.recipesnap.app.data.model.Ingredient
import com.recipesnap.app.data.model.Recipe

@Entity(tableName = "recipes")
data class RecipeEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val description: String,
    val servings: String,
    @ColumnInfo(name = "prep_time_minutes")
    val prepTimeMinutes: Int?,
    @ColumnInfo(name = "cook_time_minutes")
    val cookTimeMinutes: Int?,
    val category: String,
    val ingredients: List<Ingredient>,
    val steps: List<String>,
    val notes: String,
    @ColumnInfo(name = "source_image_path")
    val sourceImagePath: String?,
    @ColumnInfo(name = "is_favorite", defaultValue = "0")
    val isFavorite: Boolean = false,
    @ColumnInfo(name = "created_at_millis")
    val createdAtMillis: Long,
    @ColumnInfo(name = "updated_at_millis")
    val updatedAtMillis: Long
) {
    fun toDomain(): Recipe {
        return Recipe(
            id = id,
            title = title,
            description = description,
            servings = servings,
            prepTimeMinutes = prepTimeMinutes,
            cookTimeMinutes = cookTimeMinutes,
            category = category,
            ingredients = ingredients,
            steps = steps,
            notes = notes,
            sourceImagePath = sourceImagePath,
            isFavorite = isFavorite,
            createdAtMillis = createdAtMillis,
            updatedAtMillis = updatedAtMillis
        )
    }

    companion object {
        fun fromDomain(recipe: Recipe): RecipeEntity {
            return RecipeEntity(
                id = recipe.id,
                title = recipe.title,
                description = recipe.description,
                servings = recipe.servings,
                prepTimeMinutes = recipe.prepTimeMinutes,
                cookTimeMinutes = recipe.cookTimeMinutes,
                category = recipe.category,
                ingredients = recipe.ingredients,
                steps = recipe.steps,
                notes = recipe.notes,
                sourceImagePath = recipe.sourceImagePath,
                isFavorite = recipe.isFavorite,
                createdAtMillis = recipe.createdAtMillis,
                updatedAtMillis = recipe.updatedAtMillis
            )
        }
    }
}
