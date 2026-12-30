package com.recipesnap.app

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute : NavKey

@Serializable
data class GroupRecipesRoute(
    val groupName: String,
    val favoritesOnly: Boolean = false,
) : NavKey

@Serializable
data object UnorganizedRoute : NavKey

@Serializable
data object QrScanRoute : NavKey

@Serializable
data class RecipeFeedRoute(
    val title: String,
    val category: String? = null,
    val searchQuery: String? = null,
    val favoritesOnly: Boolean = false,
    val initialRecipeId: Long? = null,
    val sortAlphabetically: Boolean = false,
) : NavKey

@Serializable
data object LiveScanRoute : NavKey

@Serializable
data object RapidScanRoute : NavKey

@Serializable
data class ScanRoute(
    val initialAction: String? = null,
) : NavKey

object ScanAction {
    const val CAMERA = "CAMERA"
    const val PICK_PHOTO = "PICK_PHOTO"
    const val UPLOAD_DOC = "UPLOAD_DOC"
}

@Serializable
data object ReviewEditRoute : NavKey

@Serializable
data object BatchImportRoute : NavKey

@Serializable
data class RecipeDetailRoute(
    val recipeId: Long,
) : NavKey

@Serializable
data object SettingsRoute : NavKey
