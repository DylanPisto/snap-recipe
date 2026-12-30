package com.recipesnap.app.data.docs

import com.recipesnap.app.data.model.Ingredient
import com.recipesnap.app.data.model.Recipe
import com.recipesnap.app.data.scanner.DocxStructuredExtractor
import com.recipesnap.app.data.scanner.MultiRecipeDocumentParser
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeDocxExporterTest {

    @Test
    fun exportToDocx_buildsValidOoxmlArchiveGroupedInPreferredCategoryOrder() {
        val recipes = listOf(
            Recipe(
                id = 1,
                title = "Brown Butter Brioche",
                category = "Pastry",
                servings = "2 loaves",
                prepTimeMinutes = 25,
                cookTimeMinutes = 30,
                ingredients = listOf(
                    Ingredient("500g", "bread flour"),
                    Ingredient("1/2 cup", "warm milk"),
                    Ingredient("125g", "unsalted butter"),
                ),
                steps = listOf("Knead until windowpane.", "Bake at 190°C for 30 min."),
                notes = "Great with jam & sea salt.",
                isFavorite = true,
            ),
            Recipe(
                id = 2,
                title = "Smoky Brisket Rub",
                category = "Weeknight BBQ",
                ingredients = listOf(
                    Ingredient("2 tbsp", "smoked paprika"),
                    Ingredient("1 tbsp", "coarse salt"),
                ),
                steps = listOf("Whisk all spices together."),
            ),
            Recipe(
                id = 3,
                title = "Quick Herb Oil",
                category = "",
                ingredients = listOf(
                    Ingredient("100ml", "olive oil"),
                    Ingredient("1 bunch", "parsley"),
                ),
                steps = listOf("Blanch herbs & blitz with oil."),
            ),
        )

        val summary = RecipeDocxExporter.exportToDocx(
            recipes = recipes,
            customGroups = listOf("Weeknight BBQ", "Holiday Baking"),
            preferredOrder = listOf("Weeknight BBQ", "Pastry", "Holiday Baking"),
            exportDate = "2026-12-30",
        )

        assertEquals(3, summary.recipeCount)
        assertEquals(listOf("Weeknight BBQ", "Pastry", "Holiday Baking", "Unorganized"), summary.categoryNames)

        val entries = mutableSetOf<String>()
        ZipInputStream(ByteArrayInputStream(summary.bytes)).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                entries.add(e.name)
                e = zip.nextEntry
            }
        }
        assertTrue("[Content_Types].xml" in entries)
        assertTrue("_rels/.rels" in entries)
        assertTrue("word/document.xml" in entries)
        assertTrue("word/styles.xml" in entries)
        assertTrue("word/numbering.xml" in entries)
        assertTrue("word/_rels/document.xml.rels" in entries)
    }

    @Test
    fun exportToDocx_roundTripsCleanlyThroughMultiRecipeDocumentParserPreservingCustomCategories() {
        val recipes = listOf(
            Recipe(
                id = 1,
                title = "Grandma's Sunday Gravy",
                category = "Mom's Classics",
                servings = "6",
                prepTimeMinutes = 20,
                cookTimeMinutes = 90,
                ingredients = listOf(
                    Ingredient("800g", "San Marzano tomatoes"),
                    Ingredient("4 cloves", "garlic"),
                    Ingredient("1/4 cup", "olive oil"),
                ),
                steps = listOf(
                    "Sweat garlic gently in olive oil.",
                    "Simmer crushed tomatoes for 90 minutes.",
                ),
                notes = "Finish with fresh basil.",
                isFavorite = true,
            ),
            Recipe(
                id = 2,
                title = "Lemon Curd",
                category = "Pastry",
                servings = "2 jars",
                prepTimeMinutes = 10,
                cookTimeMinutes = 15,
                ingredients = listOf(
                    Ingredient("150g", "lemon juice"),
                    Ingredient("180g", "caster sugar"),
                    Ingredient("3", "eggs"),
                ),
                steps = listOf("Whisk over bain-marie until 82°C."),
            ),
            Recipe(
                id = 3,
                title = "Midnight Chili Crisp",
                category = "",
                ingredients = listOf(
                    Ingredient("100ml", "neutral oil"),
                    Ingredient("3 tbsp", "chili flakes"),
                ),
                steps = listOf("Pour hot oil over aromatics & chili."),
            ),
        )

        val summary = RecipeDocxExporter.exportToDocx(
            recipes = recipes,
            customGroups = listOf("Mom's Classics", "Empty Custom Group"),
            preferredOrder = listOf("Mom's Classics", "Pastry", "Empty Custom Group"),
            exportDate = "2026-12-30",
        )

        val blocks = DocxStructuredExtractor.extractBlocksFromDocx(summary.bytes)
        val imported = MultiRecipeDocumentParser.parseStructuredBlocks(
            blocks = blocks,
            sourceLabel = "SnapRecipe_Cookbook_2026-12-30.docx",
        )

        assertEquals(3, imported.drafts.size)

        val gravy = imported.drafts[0]
        assertEquals("Grandma's Sunday Gravy", gravy.title)
        assertEquals("Mom's Classics", gravy.category)
        assertEquals("6", gravy.servings)
        assertEquals("20", gravy.prepTimeMinutes)
        assertEquals("90", gravy.cookTimeMinutes)
        assertEquals(3, gravy.ingredients.size)
        assertEquals(2, gravy.steps.size)
        assertTrue(gravy.notes.contains("basil"))

        val curd = imported.drafts[1]
        assertEquals("Lemon Curd", curd.title)
        assertEquals("Pastry", curd.category)
        assertEquals("2 jars", curd.servings)
        assertEquals(3, curd.ingredients.size)

        val crisp = imported.drafts[2]
        assertEquals("Midnight Chili Crisp", crisp.title)
        assertEquals("", crisp.category)
        assertEquals(2, crisp.ingredients.size)
    }
}
