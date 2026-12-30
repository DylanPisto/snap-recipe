package com.recipesnap.app.data

import com.recipesnap.app.data.local.ImageStorage
import com.recipesnap.app.data.local.RecipeDao
import com.recipesnap.app.data.local.RecipeEntity
import com.recipesnap.app.data.model.Recipe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

interface RecipeRepository {
    val currentRecipes: List<Recipe>
        get() = emptyList()

    fun observeRecipes(): Flow<List<Recipe>>
    fun observeRecipe(id: Long): Flow<Recipe?>
    suspend fun getRecipe(id: Long): Recipe?
    suspend fun saveRecipe(recipe: Recipe): Long
    suspend fun setFavorite(id: Long, isFavorite: Boolean)
    suspend fun assignCategory(id: Long, category: String)
    suspend fun clearCategory(category: String)
    suspend fun deleteRecipe(id: Long)
    suspend fun deleteAllRecipes() = Unit
}

class RoomRecipeRepository(
    private val dao: RecipeDao,
    private val imageStorage: ImageStorage,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : RecipeRepository {

    private val recipesState: StateFlow<List<Recipe>> = dao.observeAll()
        .map { entities -> entities.map { it.toDomain() } }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList()
        )

    override val currentRecipes: List<Recipe>
        get() = recipesState.value

    override fun observeRecipes(): Flow<List<Recipe>> = recipesState

    override fun observeRecipe(id: Long): Flow<Recipe?> {
        return recipesState
            .map { recipes -> recipes.firstOrNull { it.id == id } }
            .distinctUntilChanged()
    }

    override suspend fun getRecipe(id: Long): Recipe? {
        recipesState.value.firstOrNull { it.id == id }?.let { return it }
        return dao.getById(id)?.toDomain()
    }

    override suspend fun saveRecipe(recipe: Recipe): Long {
        val entity = RecipeEntity.fromDomain(recipe)
        return if (recipe.id == 0L) {
            dao.insert(entity)
        } else {
            val existing = dao.getById(recipe.id)
            val toSave = entity.copy(
                createdAtMillis = existing?.createdAtMillis ?: entity.createdAtMillis
            )
            dao.update(toSave)
            recipe.id
        }
    }

    override suspend fun setFavorite(id: Long, isFavorite: Boolean) {
        dao.updateFavorite(id, isFavorite, System.currentTimeMillis())
    }

    override suspend fun assignCategory(id: Long, category: String) {
        dao.updateCategory(id, category.trim(), System.currentTimeMillis())
    }

    override suspend fun clearCategory(category: String) {
        val clean = category.trim()
        if (clean.isEmpty()) return
        dao.clearCategory(clean, System.currentTimeMillis())
    }

    override suspend fun deleteRecipe(id: Long) {
        val existing = dao.getById(id)
        dao.deleteById(id)
        imageStorage.deleteImageFile(existing?.sourceImagePath)
    }

    override suspend fun deleteAllRecipes() {
        val paths = recipesState.value.mapNotNull { it.sourceImagePath }
        dao.deleteAll()
        paths.forEach { imageStorage.deleteImageFile(it) }
    }
}
