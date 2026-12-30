package com.recipesnap.app.ui.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.recipesnap.app.data.RecipeRepository
import com.recipesnap.app.data.local.ApiKeyStore
import com.recipesnap.app.data.local.ExploreGroupStore
import com.recipesnap.app.data.model.Recipe
import com.recipesnap.app.data.model.RecipeFilter
import com.recipesnap.app.data.model.RecipeGroup
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class HomeTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    LIBRARY("The Library", Icons.Filled.CollectionsBookmark, Icons.Outlined.CollectionsBookmark),
    SEARCH("Search", Icons.Filled.Search, Icons.Outlined.Search),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings),
}

data class HomeUiState(
    val totalRecipeCount: Int = 0,
    val favoriteCount: Int = 0,
    val unorganizedCount: Int = 0,
    val groups: List<RecipeGroup> = emptyList(),
    val suggestedIngredients: List<String> = emptyList(),
    val searchQuery: String = "",
    val searchMatchCount: Int = 0,
    val matchingRecipes: List<Recipe> = emptyList(),
    val hasApiKey: Boolean = false,
    val isLoading: Boolean = true,
)

class HomeViewModel(
    private val repository: RecipeRepository,
    apiKeyStore: ApiKeyStore,
    private val exploreGroupStore: ExploreGroupStore,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")

    val uiState: StateFlow<HomeUiState> = combine(
        repository.observeRecipes(),
        searchQuery,
        apiKeyStore.settings,
        exploreGroupStore.state,
    ) { recipes, query, settings, groupPrefs ->
        val trimmed = query.trim()
        val matches = if (trimmed.isEmpty()) {
            emptyList()
        } else {
            RecipeFilter.filterRecipes(
                recipes = recipes,
                searchQuery = trimmed,
            )
        }
        HomeUiState(
            totalRecipeCount = recipes.size,
            favoriteCount = recipes.count { it.isFavorite },
            unorganizedCount = recipes.count { it.category.isBlank() },
            groups = RecipeFilter.buildGroups(
                recipes = recipes,
                customGroups = groupPrefs.customGroups,
                preferredOrder = groupPrefs.groupOrder,
                includeUncategorized = false,
            ),
            suggestedIngredients = RecipeFilter.extractSuggestedIngredients(recipes, 10),
            searchQuery = query,
            searchMatchCount = matches.size,
            matchingRecipes = matches,
            hasApiKey = settings.hasApiKey,
            isLoading = false,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = HomeUiState(),
    )

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun addExploreGroup(name: String) {
        val currentOrder = uiState.value.groups.map { it.name }
        exploreGroupStore.addGroup(name, currentOrder)
    }

    fun moveExploreGroup(fromName: String, toName: String) {
        val currentOrder = uiState.value.groups.map { it.name }.toMutableList()
        val fromIndex = currentOrder.indexOfFirst { it.equals(fromName, ignoreCase = true) }
        val toIndex = currentOrder.indexOfFirst { it.equals(toName, ignoreCase = true) }
        if (fromIndex == -1 || toIndex == -1 || fromIndex == toIndex) return
        val moved = currentOrder.removeAt(fromIndex)
        currentOrder.add(toIndex, moved)
        exploreGroupStore.saveOrder(currentOrder)
    }

    fun deleteExploreGroup(groupName: String) {
        val clean = groupName.trim()
        if (clean.isEmpty()) return
        exploreGroupStore.removeGroup(clean)
        viewModelScope.launch {
            repository.clearCategory(clean)
        }
    }

    companion object {
        fun factory(
            repository: RecipeRepository,
            apiKeyStore: ApiKeyStore,
            exploreGroupStore: ExploreGroupStore,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return HomeViewModel(repository, apiKeyStore, exploreGroupStore) as T
            }
        }
    }
}
