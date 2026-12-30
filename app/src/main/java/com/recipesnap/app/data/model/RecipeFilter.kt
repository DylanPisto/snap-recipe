package com.recipesnap.app.data.model

import java.util.Locale

object RecipeFilter {
    const val UNCATEGORIZED_LABEL = "Uncategorized"
    const val UNORGANIZED_LABEL = "Unorganized"
    const val FAVORITES_LABEL = "Favourites"

    fun filterRecipes(
        recipes: List<Recipe>,
        category: String? = null,
        searchQuery: String? = null,
        favoritesOnly: Boolean = false
    ): List<Recipe> {
        val trimmedCategory = category?.trim().orEmpty()
        val trimmedQuery = searchQuery?.trim().orEmpty()

        return recipes.filter { recipe ->
            val matchesFavorite = !favoritesOnly || recipe.isFavorite
            val matchesCategory = when {
                trimmedCategory.isEmpty() -> true
                trimmedCategory.equals(FAVORITES_LABEL, ignoreCase = true) -> recipe.isFavorite
                trimmedCategory.equals(UNCATEGORIZED_LABEL, ignoreCase = true) ||
                    trimmedCategory.equals(UNORGANIZED_LABEL, ignoreCase = true) -> recipe.category.isBlank()
                else -> recipe.category.trim().equals(trimmedCategory, ignoreCase = true)
            }
            val matchesQuery = if (trimmedQuery.isEmpty()) {
                true
            } else {
                recipe.title.contains(trimmedQuery, ignoreCase = true) ||
                    recipe.description.contains(trimmedQuery, ignoreCase = true) ||
                    recipe.category.contains(trimmedQuery, ignoreCase = true) ||
                    recipe.notes.contains(trimmedQuery, ignoreCase = true) ||
                    recipe.ingredients.any { ingredient ->
                        ingredient.name.contains(trimmedQuery, ignoreCase = true) ||
                            ingredient.quantity.contains(trimmedQuery, ignoreCase = true)
                    } ||
                    recipe.steps.any { step ->
                        step.contains(trimmedQuery, ignoreCase = true)
                    }
            }
            matchesFavorite && matchesCategory && matchesQuery
        }
    }

    fun buildGroups(
        recipes: List<Recipe>,
        customGroups: List<String> = emptyList(),
        preferredOrder: List<String> = emptyList(),
        includeUncategorized: Boolean = true
    ): List<RecipeGroup> {
        val merged = linkedMapOf<String, RecipeGroup>()
        val grouped = recipes.groupBy { recipe ->
            val trimmed = recipe.category.trim()
            if (trimmed.isEmpty()) {
                UNCATEGORIZED_LABEL.lowercase(Locale.ROOT)
            } else {
                trimmed.lowercase(Locale.ROOT)
            }
        }

        for ((key, groupRecipes) in grouped) {
            val rawCategory = groupRecipes.first().category.trim()
            val isUncategorized = rawCategory.isEmpty()
            if (!isUncategorized || includeUncategorized) {
                val label = if (isUncategorized) UNCATEGORIZED_LABEL else rawCategory
                val coverImagePath = groupRecipes.firstNotNullOfOrNull { it.sourceImagePath }
                merged[key] = RecipeGroup(
                    name = label,
                    count = groupRecipes.size,
                    coverImagePath = coverImagePath,
                    isUncategorized = isUncategorized
                )
            }
        }

        for (custom in customGroups) {
            val clean = custom.trim()
            if (clean.isNotEmpty()) {
                val key = clean.lowercase(Locale.ROOT)
                if (!merged.containsKey(key)) {
                    merged[key] = RecipeGroup(
                        name = clean,
                        count = 0,
                        coverImagePath = null,
                        isUncategorized = false
                    )
                }
            }
        }

        if (merged.isEmpty()) {
            return emptyList()
        }

        val orderLookup = preferredOrder
            .map { it.trim().lowercase(Locale.ROOT) }
            .withIndex()
            .associate { it.value to it.index }

        return merged.values.sortedWith(
            compareBy<RecipeGroup> { orderLookup[it.name.lowercase(Locale.ROOT)] ?: Int.MAX_VALUE }
                .thenBy { it.isUncategorized }
                .thenByDescending { it.count }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
    }

    fun extractSuggestedIngredients(
        recipes: List<Recipe>,
        limit: Int = 10
    ): List<String> {
        if (recipes.isEmpty()) {
            return emptyList()
        }

        val counts = linkedMapOf<String, Pair<String, Int>>()
        for (recipe in recipes) {
            val seenInRecipe = linkedSetOf<String>()
            for (ingredient in recipe.ingredients) {
                val base = ingredient.name
                    .substringBefore(',')
                    .substringBefore('(')
                    .trim()
                if (base.length in 2..28) {
                    val key = base.lowercase(Locale.ROOT)
                    if (seenInRecipe.add(key)) {
                        val existing = counts[key]
                        counts[key] = if (existing == null) {
                            base to 1
                        } else {
                            existing.first to (existing.second + 1)
                        }
                    }
                }
            }
        }

        return counts.values
            .sortedWith(
                compareByDescending<Pair<String, Int>> { it.second }
                    .thenBy { it.first.lowercase(Locale.ROOT) }
            )
            .take(limit)
            .map { it.first }
    }
}
