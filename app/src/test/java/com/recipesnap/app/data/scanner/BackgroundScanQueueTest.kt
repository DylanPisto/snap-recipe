package com.recipesnap.app.data.scanner

import android.net.Uri
import com.recipesnap.app.data.RecipeRepository
import com.recipesnap.app.data.gemini.RecipeScanner
import com.recipesnap.app.data.gemini.ScanResult
import com.recipesnap.app.data.local.PreparedScanMedia
import com.recipesnap.app.data.model.Ingredient
import com.recipesnap.app.data.model.Recipe
import com.recipesnap.app.data.model.RecipeDraft
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundScanQueueTest {

    private class FakeRepo : RecipeRepository {
        val saved = CopyOnWriteArrayList<Recipe>()
        private val nextId = AtomicInteger(1)
        private val flow = MutableStateFlow<List<Recipe>>(emptyList())

        override fun observeRecipes(): Flow<List<Recipe>> = flow
        override fun observeRecipe(id: Long): Flow<Recipe?> = MutableStateFlow(saved.firstOrNull { it.id == id })
        override suspend fun getRecipe(id: Long): Recipe? = saved.firstOrNull { it.id == id }
        override suspend fun saveRecipe(recipe: Recipe): Long {
            val id = nextId.getAndIncrement().toLong()
            saved.add(recipe.copy(id = id))
            flow.value = saved.toList()
            return id
        }
        override suspend fun setFavorite(id: Long, isFavorite: Boolean) = Unit
        override suspend fun assignCategory(id: Long, category: String) = Unit
        override suspend fun clearCategory(category: String) = Unit
        override suspend fun deleteRecipe(id: Long) = Unit
    }

    @Test
    fun processesAtMostTwoAtATimeAndSavesAllToUnorganized() = runBlocking {
        val activeNow = AtomicInteger(0)
        val peakActive = AtomicInteger(0)
        val scanCounter = AtomicInteger(0)
        val repo = FakeRepo()

        val fakeScanner = object : RecipeScanner {
            override suspend fun scanRecipeImage(
                base64Image: String,
                mimeType: String,
                apiKey: String,
                model: String,
                sourceImagePath: String?,
            ): ScanResult {
                val now = activeNow.incrementAndGet()
                peakActive.updateAndGet { prev -> maxOf(prev, now) }
                delay(40L)
                activeNow.decrementAndGet()
                val idx = scanCounter.incrementAndGet()
                return ScanResult.Success(
                    RecipeDraft(
                        title = "Page Recipe $idx",
                        category = "Baking", // Should be stripped to Unorganized ("")
                        ingredients = listOf(Ingredient("100g", "Flour")),
                        steps = listOf("Mix well"),
                        sourceImagePath = sourceImagePath,
                    )
                )
            }

            override suspend fun scanRecipeDocument(
                base64Document: String,
                mimeType: String,
                apiKey: String,
                model: String,
                sourceLabel: String,
            ): ScanResult = ScanResult.NotARecipe("unused")

            override suspend fun scanRecipeText(
                textContent: String,
                apiKey: String,
                model: String,
                sourceLabel: String,
            ): ScanResult = ScanResult.NotARecipe("unused")
        }

        val queue = BackgroundScanQueue(
            prepareImage = { _, _ ->
                PreparedScanMedia.Image(
                    jpegBytes = byteArrayOf(1, 2, 3),
                    base64Jpeg = "AQID",
                    persistedFilePath = "/tmp/fake.jpg",
                )
            },
            deleteImageFile = {},
            scanner = fakeScanner,
            repository = repo,
            getApiSettings = { "" to "gemini-2.5-flash" },
            maxConcurrency = 2,
            dispatcher = Dispatchers.Default,
            autoResetDelayMs = 0L,
        )

        repeat(5) {
            queue.enqueueJob {
                PreparedScanMedia.Image(
                    jpegBytes = byteArrayOf(1, 2, 3),
                    base64Jpeg = "AQID",
                    persistedFilePath = "/tmp/fake.jpg",
                )
            }
        }

        val deadline = System.currentTimeMillis() + 5_000L
        while (queue.state.value.completedCount < 5 && System.currentTimeMillis() < deadline) {
            delay(15L)
        }

        assertEquals(5, repo.saved.size)
        assertTrue("Expected max concurrency <= 2, got ${peakActive.get()}", peakActive.get() <= 2)
        assertTrue("Expected all saved recipes to be Unorganized", repo.saved.all { it.category.isEmpty() })
        assertEquals(5, queue.state.value.completedCount)
        assertEquals(0, queue.state.value.activeCount)
    }
}
