package com.recipesnap.app.data.web

import com.recipesnap.app.data.docs.RecipeDocxExporter
import com.recipesnap.app.data.model.Ingredient
import com.recipesnap.app.data.model.Recipe
import com.recipesnap.app.data.scanner.DocxStructuredExtractor
import com.recipesnap.app.data.scanner.MultiRecipeDocumentParser
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalCookbookServerTest {

    private class FakeCookbookDataSource(
        initialRecipes: List<Recipe>,
    ) : LocalCookbookDataSource {
        val storedRecipes = initialRecipes.toMutableList()
        val storedCustomGroups = mutableListOf("Mom's Classics")
        val storedGroupOrder = mutableListOf("Mom's Classics", "Pastry")
        private var nextId = (initialRecipes.maxOfOrNull { it.id } ?: 0L) + 1L

        override fun getRecipes(): List<Recipe> = storedRecipes.toList()
        override fun getCustomGroups(): List<String> = storedCustomGroups.toList()
        override fun getGroupOrder(): List<String> = storedGroupOrder.toList()
        override fun getUnitSystemName(): String = "ORIGINAL"
        override fun getAllowedPhotoDir(): File? = null

        override suspend fun saveRecipe(recipe: Recipe): Long {
            val idx = storedRecipes.indexOfFirst { it.id == recipe.id && recipe.id > 0L }
            return if (idx >= 0) {
                storedRecipes[idx] = recipe
                recipe.id
            } else {
                val id = nextId++
                storedRecipes.add(recipe.copy(id = id))
                id
            }
        }

        override suspend fun setFavorite(id: Long, isFavorite: Boolean) {
            val idx = storedRecipes.indexOfFirst { it.id == id }
            if (idx >= 0) {
                storedRecipes[idx] = storedRecipes[idx].copy(isFavorite = isFavorite)
            }
        }

        override suspend fun deleteRecipe(id: Long) {
            storedRecipes.removeAll { it.id == id }
        }

        override fun ensureCategoryExists(category: String) {
            val clean = category.trim()
            if (clean.isNotEmpty() && storedCustomGroups.none { it.equals(clean, ignoreCase = true) }) {
                storedCustomGroups.add(clean)
            }
        }
    }

    @Test
    fun endToEndLocalWebsiteServesHtmlRequiresTokenEditsRecipesAndRoundTripsDocx() {
        val dataSource = FakeCookbookDataSource(
            listOf(
                Recipe(
                    id = 1L,
                    title = "Brown Butter Brioche",
                    category = "Pastry",
                    servings = "2 loaves",
                    ingredients = listOf(
                        Ingredient("500g", "bread flour"),
                        Ingredient("1/2 cup", "warm milk"),
                    ),
                    steps = listOf("Knead dough.", "Bake at 190°C."),
                )
            )
        )

        val server = LocalCookbookServer(
            dataSource = dataSource,
            htmlTemplateProvider = { "<html><meta name=\"snap-token\" content=\"__SNAP_TOKEN__\"><body>SnapRecipe</body></html>" },
            preferredPort = 0,
            bindAddress = InetAddress.getLoopbackAddress(),
        )

        val session = server.start()
        assertNotNull(session)
        session!!

        try {
            // 1. Main website route injects session token
            val pageConn = URL(session.url).openConnection() as HttpURLConnection
            assertEquals(200, pageConn.responseCode)
            val html = pageConn.inputStream.bufferedReader().readText()
            assertTrue(html.contains(session.token))
            assertTrue(html.contains("SnapRecipe"))

            // 2. API without valid token is rejected (403)
            val unauthConn = URL("http://${session.hostIp}:${session.port}/api/state?t=wrong1").openConnection() as HttpURLConnection
            assertEquals(403, unauthConn.responseCode)

            // 3. GET /api/state returns recipes & custom groups
            val stateConn = URL("http://${session.hostIp}:${session.port}/api/state?t=${session.token}").openConnection() as HttpURLConnection
            assertEquals(200, stateConn.responseCode)
            val stateJson = stateConn.inputStream.bufferedReader().readText()
            assertTrue(stateJson.contains("Brown Butter Brioche"))
            assertTrue(stateJson.contains("Mom's Classics"))

            // 4. POST /api/recipe creates a new recipe in a brand-new category
            val createConn = (URL("http://${session.hostIp}:${session.port}/api/recipe?t=${session.token}").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            val payload = """
                {
                  "id": 0,
                  "title": "Weeknight Chili",
                  "category": "Cozy Soups",
                  "servings": "4",
                  "prepTimeMinutes": 15,
                  "cookTimeMinutes": 40,
                  "ingredientLines": ["500g ground beef", "1 1/2 cups kidney beans"],
                  "steps": ["Brown beef.", "Simmer 40 minutes."],
                  "notes": "Top with cheddar."
                }
            """.trimIndent()
            createConn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            assertEquals(200, createConn.responseCode)
            assertEquals(2, dataSource.storedRecipes.size)
            assertTrue(dataSource.storedCustomGroups.contains("Cozy Soups"))
            val created = dataSource.storedRecipes.last()
            assertEquals("500g", created.ingredients[0].quantity)
            assertEquals("ground beef", created.ingredients[0].name)

            // 5. GET /api/export/docx streams a real .docx containing both recipes & categories
            val docxConn = URL("http://${session.hostIp}:${session.port}/api/export/docx?t=${session.token}").openConnection() as HttpURLConnection
            assertEquals(200, docxConn.responseCode)
            assertEquals(RecipeDocxExporter.DOCX_MIME_TYPE, docxConn.contentType)
            val exportedBytes = docxConn.inputStream.readBytes()
            val parsedBack = MultiRecipeDocumentParser.parseStructuredBlocks(
                DocxStructuredExtractor.extractBlocksFromDocx(exportedBytes),
                sourceLabel = "SnapRecipe_Cookbook.docx",
            )
            assertEquals(2, parsedBack.drafts.size)

            // 6. POST /api/import/docx imports uploaded .docx straight into dataSource
            val extraDocx = RecipeDocxExporter.exportToDocx(
                recipes = listOf(
                    Recipe(
                        id = 99L,
                        title = "Garlic Confit",
                        category = "Pantry Basics",
                        ingredients = listOf(Ingredient("3 heads", "garlic"), Ingredient("250ml", "olive oil")),
                        steps = listOf("Poach gently at 110°C for 1 hour."),
                    )
                )
            ).bytes
            val importConn = (URL("http://${session.hostIp}:${session.port}/api/import/docx?t=${session.token}&name=pantry.docx").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", RecipeDocxExporter.DOCX_MIME_TYPE)
            }
            importConn.outputStream.use { it.write(extraDocx) }
            assertEquals(200, importConn.responseCode)
            assertTrue(dataSource.storedRecipes.any { it.title == "Garlic Confit" && it.category == "Pantry Basics" })

            // 7. POST /api/recipe/<id>/favorite toggles favorite & DELETE removes recipe
            val favConn = (URL("http://${session.hostIp}:${session.port}/api/recipe/1/favorite?t=${session.token}").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
            }
            assertEquals(200, favConn.responseCode)
            assertTrue(dataSource.storedRecipes.first { it.id == 1L }.isFavorite)

            val delConn = (URL("http://${session.hostIp}:${session.port}/api/recipe/${created.id}?t=${session.token}").openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
            }
            assertEquals(200, delConn.responseCode)
            assertTrue(dataSource.storedRecipes.none { it.id == created.id })
        } finally {
            server.stop()
        }
    }
}
