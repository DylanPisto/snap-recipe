package com.recipesnap.app.data.scanner

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiRecipeDocumentParserTest {

    private fun buildDocx(paragraphs: List<Triple<String?, Boolean, String>>): ByteArray {
        val xml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""")
            for ((style, isList, text) in paragraphs) {
                append("<w:p>")
                if (style != null || isList) {
                    append("<w:pPr>")
                    if (style != null) {
                        append("""<w:pStyle w:val="$style"/>""")
                    }
                    if (isList) {
                        append("<w:numPr><w:ilvl w:val=\"0\"/><w:numId w:val=\"1\"/></w:numPr>")
                    }
                    append("</w:pPr>")
                }
                val escaped = text
                    .replace("&", "&amp;")
                    .replace("<", "&lt;")
                    .replace(">", "&gt;")
                append("<w:r><w:t>$escaped</w:t></w:r>")
                append("</w:p>")
            }
            append("</w:body></w:document>")
        }
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(xml.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    @Test
    fun splitsHeading1CompendiumIncludingIngredientOnlyAndMethodOnlyRecipes() {
        val docx = buildDocx(
            listOf(
                Triple("Title", false, "Professional Kitchen Recipe Compendium"),
                Triple("Heading1", false, "Shellfish Bisque"),
                Triple("Heading2", false, "Ingredients"),
                Triple(null, true, "450g butter"),
                Triple(null, true, "300g plain flour"),
                Triple("Heading2", false, "Method"),
                Triple(null, false, "Roast shells. Sweat mirepoix and simmer for 1.5 hours."),
                Triple("Heading1", false, "Singapore Lobster Sauce"),
                Triple("Heading2", false, "Ingredients"),
                Triple(null, true, "3 lobster"),
                Triple(null, true, "60g butter"),
                Triple(null, true, "500g lobster stock"),
                Triple("Heading1", false, "Venison Sauce"),
                Triple("Heading2", false, "Method"),
                Triple(null, false, "Roast venison bones and trim. Simmer for 45 minutes and pass.")
            )
        )

        val blocks = DocxStructuredExtractor.extractBlocksFromDocx(docx)
        val batch = MultiRecipeDocumentParser.parseStructuredBlocks(
            blocks = blocks,
            sourceLabel = "Recipes - Sauces, Dressings, Oils & Stocks.docx"
        )

        assertEquals(3, batch.drafts.size)
        assertEquals(
            listOf("Shellfish Bisque", "Singapore Lobster Sauce", "Venison Sauce"),
            batch.drafts.map { it.title }
        )
        assertEquals(2, batch.drafts[0].ingredients.size)
        assertTrue(batch.drafts[0].steps.isNotEmpty())
        assertEquals(3, batch.drafts[1].ingredients.size)
        assertTrue(batch.drafts[1].steps.isEmpty())
        assertTrue(batch.drafts[2].steps.isNotEmpty())
        assertEquals("Sauces", batch.suggestedGroup)
    }

    @Test
    fun keepsSubRecipesInsideParentDishAndSkipsNonRecipeReferenceNotes() {
        val docx = buildDocx(
            listOf(
                Triple("Title", false, "Scallop Mousse"),
                Triple("Heading2", false, "Ingredients"),
                Triple(null, true, "200g scallop"),
                Triple(null, true, "200ml cream"),
                Triple("Heading2", false, "Method"),
                Triple(null, false, "Blitz in chilled robo coupe and pass through drum sieve."),
                Triple("Title", false, "Romanesco Cauliflower / Spring Vegetable Salad"),
                Triple("Heading2", false, "Components"),
                Triple(null, true, "Asparagus"),
                Triple(null, true, "Kale vinaigrette"),
                Triple("Heading2", false, "Sub-Recipes"),
                Triple("Heading3", false, "Kale Vinaigrette"),
                Triple(null, true, "3 bunches kale"),
                Triple(null, true, "175ml olive oil"),
                Triple(null, false, "Method: Blanch kale until soft and blend with olive oil."),
                Triple("Title", false, "Note on Large Multi-Component PDFs"),
                Triple(null, false, "The following multi-page PDF recipes are included by reference:"),
                Triple(null, true, "Turbot Royale.pdf (Turbot, verjus jelly)"),
                Triple(null, true, "Tonic of Botanicals.pdf (Herb tonic base)")
            )
        )

        val blocks = DocxStructuredExtractor.extractBlocksFromDocx(docx)
        val batch = MultiRecipeDocumentParser.parseStructuredBlocks(
            blocks = blocks,
            sourceLabel = "Recipes - Mains, Starters & Tasting Dishes.docx"
        )

        assertEquals(2, batch.drafts.size)
        assertEquals(
            listOf("Scallop Mousse", "Romanesco Cauliflower / Spring Vegetable Salad"),
            batch.drafts.map { it.title }
        )
        // Sub-recipe ingredients and method stay inside parent dish
        assertTrue(batch.drafts[1].ingredients.any { it.name.contains("kale", ignoreCase = true) })
        assertTrue(batch.drafts[1].steps.any { it.contains("Blanch kale", ignoreCase = true) })
        // Non-recipe reference note is cleanly skipped
        assertEquals(listOf("Note on Large Multi-Component PDFs"), batch.skippedHeadings)
    }

    @Test
    fun handlesCategoryContainersAndMixedParentSubRecipes() {
        val pureesDocx = buildDocx(
            listOf(
                Triple("Title", false, "Kitchen Prep & Component Recipes"),
                Triple("Heading1", false, "Purees"),
                Triple("Heading2", false, "Walnut Puree"),
                Triple(null, true, "200g walnuts"),
                Triple(null, true, "100ml milk"),
                Triple("Heading1", false, "Dairy & Emulsions"),
                Triple("Heading2", false, "Miso Butter"),
                Triple(null, true, "250g butter"),
                Triple(null, true, "50g white miso"),
                Triple("Heading1", false, "Seasonings & Powders"),
                Triple("Heading2", false, "Horseradish Powder"),
                Triple(null, true, "Horseradish oil"),
                Triple(null, true, "Grapeseed oil"),
                Triple(null, true, "Salt"),
                Triple(null, true, "Sugar"),
                Triple(null, true, "Malto")
            )
        )
        val pureesBatch = MultiRecipeDocumentParser.parseStructuredBlocks(
            DocxStructuredExtractor.extractBlocksFromDocx(pureesDocx),
            sourceLabel = "Recipes - Purees, Curds, Butters & Seasonings.docx"
        )
        assertEquals(listOf("Walnut Puree", "Miso Butter", "Horseradish Powder"), pureesBatch.drafts.map { it.title })
        assertEquals("Purees", pureesBatch.drafts[0].category)
        assertEquals("Dairy & Emulsions", pureesBatch.drafts[1].category)
        assertEquals("Seasonings & Powders", pureesBatch.drafts[2].category)
        assertEquals(5, pureesBatch.drafts[2].ingredients.size)

        val dessertsDocx = buildDocx(
            listOf(
                Triple("Title", false, "Professional Pastry & Dessert Recipes"),
                Triple("Title", false, "Salted Chocolate Tart (Feb 2016)"),
                Triple("Heading1", false, "Recipe 1: Sweet Pastry (Yield: 12 tart shells)"),
                Triple("Heading2", false, "Ingredients"),
                Triple(null, true, "500g flour"),
                Triple("Heading1", false, "Recipe 2: Salted Chocolate Custard (Yield: 8 tarts)"),
                Triple("Heading2", false, "Ingredients"),
                Triple(null, true, "400g dark chocolate"),
                Triple("Title", false, "Yuzu Sorbet"),
                Triple("Heading2", false, "Ingredients"),
                Triple(null, true, "300g yuzu juice")
            )
        )
        val dessertsBatch = MultiRecipeDocumentParser.parseStructuredBlocks(
            DocxStructuredExtractor.extractBlocksFromDocx(dessertsDocx),
            sourceLabel = "Recipes - Desserts, Ice Creams & Sweets.docx"
        )
        assertEquals(
            listOf("Sweet Pastry", "Salted Chocolate Custard", "Yuzu Sorbet"),
            dessertsBatch.drafts.map { it.title }
        )
        assertEquals("12 tart shells", dessertsBatch.drafts[0].servings)
        assertTrue(dessertsBatch.drafts[0].notes.contains("Salted Chocolate Tart"))
    }

    @Test
    fun singleRecipeDocumentDoesNotTriggerFalseMultiRecipeSplit() {
        val text = """
            Guinness and Star Anise Bread
            Ingredients
            Poolish:
            * 500g T55 flour
            * 700g Guinness
            Bread Dough:
            * 480g T55 flour
            * 25g salt
            Method
            Mix the poolish and leave to rise for 45 minutes. Bake at 210°C.
        """.trimIndent()

        val batch = MultiRecipeDocumentParser.parsePlainText(text, sourceLabel = "bread.txt")
        assertTrue(batch.drafts.size <= 1)
    }

    @Test
    fun mergeDraftsCombinesIngredientsStepsAndNotesCleanly() {
        val batch = MultiRecipeDocumentParser.parsePlainText(
            """
            Seaweed Crackers
            Ingredients
            * 450g seaweed paste
            * 1kg tapioca flour
            Method
            Steam for 1.5 hours and dehydrate.
            ---
            Eggplant Puree
            Ingredients
            * 2 eggplants
            * 20g miso
            Method
            Roast until soft and blitz smooth.
            """.trimIndent()
        )
        assertEquals(2, batch.drafts.size)

        val merged = MultiRecipeDocumentParser.mergeDrafts(batch.drafts[0], batch.drafts[1])
        assertEquals("Seaweed Crackers", merged.title)
        assertTrue(merged.ingredients.any { it.name.contains("Eggplant Puree") })
        assertTrue(merged.ingredients.any { it.name.contains("miso") })
        assertTrue(merged.steps.any { it.contains("Eggplant Puree:") })
    }
}
