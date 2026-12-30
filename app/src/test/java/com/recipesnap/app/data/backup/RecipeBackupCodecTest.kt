package com.recipesnap.app.data.backup

import com.recipesnap.app.data.model.Ingredient
import com.recipesnap.app.data.model.Recipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeBackupCodecTest {

    @Test
    fun roundTripsRecipesGroupsAndFavoritesCompressed() {
        val recipes = listOf(
            Recipe(
                id = 1L,
                title = "Sourdough Focaccia",
                description = "Crispy olive oil flatbread",
                servings = "8 slices",
                prepTimeMinutes = 20,
                cookTimeMinutes = 25,
                category = "Bread",
                ingredients = listOf(
                    Ingredient("500g", "Bread flour"),
                    Ingredient("380ml", "Warm water"),
                    Ingredient("10g", "Fine sea salt"),
                ),
                steps = listOf(
                    "Mix flour, water, starter, and salt until shaggy.",
                    "Dimple with olive oil and bake at 220°C for 25 minutes.",
                ),
                notes = "Great with flaky salt and rosemary.",
                isFavorite = true,
                createdAtMillis = 1_700_000_000_000L,
                updatedAtMillis = 1_700_000_050_000L,
            ),
            Recipe(
                id = 2L,
                title = "Quick Pancakes",
                category = "",
                ingredients = listOf(Ingredient("1 cup", "Flour")),
                steps = listOf("Whisk and fry."),
                isFavorite = false,
            ),
        )

        val encoded = RecipeBackupCodec.encodeGzip(
            recipes = recipes,
            customGroups = listOf("Bread", "Weekend Brunch"),
            groupOrder = listOf("bread", "weekend brunch"),
            exportedAtMillis = 1_700_123_456_789L,
        )

        // GZIP magic header bytes
        assertEquals(0x1F.toByte(), encoded[0])
        assertEquals(0x8B.toByte(), encoded[1])

        val decoded = RecipeBackupCodec.decode(encoded)
        assertEquals(1, decoded.version)
        assertEquals(1_700_123_456_789L, decoded.exportedAtMillis)
        assertEquals(listOf("Bread", "Weekend Brunch"), decoded.customGroups)
        assertEquals(listOf("bread", "weekend brunch"), decoded.groupOrder)
        assertEquals(2, decoded.recipes.size)

        val first = decoded.recipes[0].toRecipe()
        assertEquals("Sourdough Focaccia", first.title)
        assertEquals("Bread", first.category)
        assertTrue(first.isFavorite)
        assertEquals(3, first.ingredients.size)
        assertEquals(2, first.steps.size)
        assertEquals(null, first.sourceImagePath)

        val second = decoded.recipes[1].toRecipe()
        assertEquals("", second.category)
    }

    @Test
    fun decodesPlainUncompressedJsonBackupToo() {
        val rawJson = """
            {"version":1,"customGroups":["Soups"],"recipes":[{"title":"Tomato Soup","category":"Soups","ingredients":[{"quantity":"4","name":"Tomatoes"}],"steps":["Simmer and blend."]}]}
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val decoded = RecipeBackupCodec.decode(rawJson)
        assertEquals(1, decoded.recipes.size)
        assertEquals("Tomato Soup", decoded.recipes.first().title)
        assertEquals(listOf("Soups"), decoded.customGroups)
    }

    @Test
    fun deduplicationFingerprintMatchesRestoredRecipe() {
        val original = Recipe(
            id = 42L,
            title = "  Lemon Drizzle Cake ",
            category = "Baking",
            ingredients = listOf(Ingredient("200g", "Butter"), Ingredient("200g", "Sugar")),
            steps = listOf("Cream butter and sugar together until pale."),
        )
        val restored = BackupRecipeItem.fromRecipe(original).toRecipe()
        assertEquals(RecipeBackupCodec.fingerprint(original), RecipeBackupCodec.fingerprint(restored))
    }

    @Test
    fun largeLibraryCompressesCompactly() {
        val sample = (1..1_000).map { i ->
            Recipe(
                id = i.toLong(),
                title = "Family Cookbook Recipe #$i",
                description = "A hearty weeknight dish with herbs and roasted vegetables.",
                servings = "4",
                prepTimeMinutes = 15,
                cookTimeMinutes = 30,
                category = "Dinner",
                ingredients = listOf(
                    Ingredient("2 tbsp", "Olive oil"),
                    Ingredient("1", "Onion, finely diced"),
                    Ingredient("3 cloves", "Garlic, minced"),
                    Ingredient("400g", "Crushed tomatoes"),
                    Ingredient("1 tsp", "Dried oregano"),
                ),
                steps = listOf(
                    "Heat olive oil in a large pan over medium heat and soften the onion.",
                    "Stir in garlic and oregano until fragrant, then add crushed tomatoes.",
                    "Simmer gently for 25 minutes until thickened and serve hot.",
                ),
            )
        }
        val gzipped = RecipeBackupCodec.encodeGzip(
            recipes = sample,
            customGroups = listOf("Dinner", "Baking"),
            groupOrder = listOf("dinner", "baking"),
        )
        // 1,000 recipes compressed must stay well under 500 KB (~5 MB for 10,000 recipes)
        assertTrue(
            "Expected 1,000 recipes gzipped < 500 KB, got ${gzipped.size} bytes",
            gzipped.size < 500 * 1024,
        )
    }
}
