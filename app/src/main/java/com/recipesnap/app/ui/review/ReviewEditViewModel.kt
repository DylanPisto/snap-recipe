package com.recipesnap.app.ui.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.recipesnap.app.data.RecipeRepository
import com.recipesnap.app.data.model.Ingredient
import com.recipesnap.app.data.model.RecipeDraft
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReviewEditUiState(
    val draft: RecipeDraft = RecipeDraft(),
    val isSaving: Boolean = false,
    val validationError: String? = null,
    val savedRecipeId: Long? = null
)

class ReviewEditViewModel(
    initialDraft: RecipeDraft,
    private val repository: RecipeRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ReviewEditUiState(draft = ensureAtLeastOneRow(initialDraft))
    )
    val uiState: StateFlow<ReviewEditUiState> = _uiState.asStateFlow()

    fun updateTitle(value: String) = updateDraft { copy(title = value) }

    fun updateDescription(value: String) = updateDraft { copy(description = value) }

    fun updateServings(value: String) = updateDraft { copy(servings = value) }

    fun updatePrepTime(value: String) = updateDraft {
        copy(prepTimeMinutes = value.filter { it.isDigit() })
    }

    fun updateCookTime(value: String) = updateDraft {
        copy(cookTimeMinutes = value.filter { it.isDigit() })
    }

    fun updateCategory(value: String) = updateDraft { copy(category = value) }

    fun updateNotes(value: String) = updateDraft { copy(notes = value) }

    fun updateIngredientQuantity(index: Int, quantity: String) {
        updateDraft {
            val updated = ingredients.toMutableList()
            if (index in updated.indices) {
                updated[index] = updated[index].copy(quantity = quantity)
            }
            copy(ingredients = updated)
        }
    }

    fun updateIngredientName(index: Int, name: String) {
        updateDraft {
            val updated = ingredients.toMutableList()
            if (index in updated.indices) {
                updated[index] = updated[index].copy(name = name)
            }
            copy(ingredients = updated)
        }
    }

    fun addIngredient() {
        updateDraft {
            copy(ingredients = ingredients + Ingredient())
        }
    }

    fun removeIngredient(index: Int) {
        updateDraft {
            val updated = ingredients.toMutableList()
            if (index in updated.indices) {
                updated.removeAt(index)
            }
            copy(ingredients = if (updated.isEmpty()) listOf(Ingredient()) else updated)
        }
    }

    fun updateStep(index: Int, text: String) {
        updateDraft {
            val updated = steps.toMutableList()
            if (index in updated.indices) {
                updated[index] = text
            }
            copy(steps = updated)
        }
    }

    fun addStep() {
        updateDraft {
            copy(steps = steps + "")
        }
    }

    fun removeStep(index: Int) {
        updateDraft {
            val updated = steps.toMutableList()
            if (index in updated.indices) {
                updated.removeAt(index)
            }
            copy(steps = updated)
        }
    }

    fun saveRecipe() {
        val current = _uiState.value.draft
        if (current.title.isBlank()) {
            _uiState.update {
                it.copy(validationError = "Please enter a recipe title before saving.")
            }
            return
        }
        if (_uiState.value.isSaving) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, validationError = null) }
            val savedId = repository.saveRecipe(current.toRecipe())
            _uiState.update {
                it.copy(
                    isSaving = false,
                    savedRecipeId = savedId
                )
            }
        }
    }

    fun consumeSavedEvent() {
        _uiState.update { it.copy(savedRecipeId = null) }
    }

    private inline fun updateDraft(transform: RecipeDraft.() -> RecipeDraft) {
        _uiState.update { current ->
            current.copy(
                draft = current.draft.transform(),
                validationError = null
            )
        }
    }

    private fun ensureAtLeastOneRow(draft: RecipeDraft): RecipeDraft {
        val ingredients = draft.ingredients.ifEmpty { listOf(Ingredient()) }
        return draft.copy(ingredients = ingredients)
    }

    companion object {
        fun factory(
            initialDraft: RecipeDraft,
            repository: RecipeRepository
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ReviewEditViewModel(initialDraft, repository) as T
            }
        }
    }
}
