package com.recipesnap.app.data.docs

import com.recipesnap.app.data.model.Recipe
import com.recipesnap.app.data.model.RecipeFilter
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class DocxExportSummary(
    val recipeCount: Int,
    val categoryCount: Int,
    val categoryNames: List<String>,
    val bytes: ByteArray,
)

/**
 * Pure-Kotlin WordprocessingML (.docx) cookbook exporter for Google Docs, Google Drive,
 * and Microsoft Word.
 *
 * Document structure:
 * - Title: Cookbook title + export date/count subtitle
 * - Heading 1: Each category created in SnapRecipe (in custom library order)
 * - Heading 2: Each recipe title inside its category (auto-builds Google Docs outline)
 * - Heading 3: Ingredients (native bullets), Method (native numbered list), and Notes
 *
 * This exact hierarchy also round-trips cleanly back into SnapRecipe through
 * DocxStructuredExtractor + MultiRecipeDocumentParser + BatchImportScreen.
 */
object RecipeDocxExporter {

    const val DOCX_MIME_TYPE =
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

    fun exportToDocx(
        recipes: List<Recipe>,
        customGroups: List<String> = emptyList(),
        preferredOrder: List<String> = emptyList(),
        documentTitle: String = "SnapRecipe Cookbook",
        exportDate: String = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE),
    ): DocxExportSummary {
        val orderedCategories = buildOrderedCategoryEntries(
            recipes = recipes,
            customGroups = customGroups,
            preferredOrder = preferredOrder,
        )

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", buildContentTypesXml())
            writeZipEntry(zip, "_rels/.rels", buildRootRelsXml())
            writeZipEntry(zip, "word/_rels/document.xml.rels", buildDocumentRelsXml())
            writeZipEntry(zip, "word/styles.xml", buildStylesXml())
            writeZipEntry(zip, "word/numbering.xml", buildNumberingXml())
            writeZipEntry(
                zip,
                "word/document.xml",
                buildDocumentXml(
                    documentTitle = documentTitle,
                    exportDate = exportDate,
                    totalRecipes = recipes.size,
                    categories = orderedCategories,
                ),
            )
        }

        return DocxExportSummary(
            recipeCount = recipes.size,
            categoryCount = orderedCategories.size,
            categoryNames = orderedCategories.map { it.first },
            bytes = out.toByteArray(),
        )
    }

    private fun buildOrderedCategoryEntries(
        recipes: List<Recipe>,
        customGroups: List<String>,
        preferredOrder: List<String>,
    ): List<Pair<String, List<Recipe>>> {
        val groups = RecipeFilter.buildGroups(
            recipes = recipes,
            customGroups = customGroups,
            preferredOrder = preferredOrder,
            includeUncategorized = true,
        )

        val result = mutableListOf<Pair<String, List<Recipe>>>()
        val seenKeys = mutableSetOf<String>()

        for (group in groups) {
            val isUnorganized = group.isUncategorized ||
                group.name.equals(RecipeFilter.UNORGANIZED_LABEL, ignoreCase = true) ||
                group.name.equals(RecipeFilter.UNCATEGORIZED_LABEL, ignoreCase = true)
            val displayName = if (isUnorganized) RecipeFilter.UNORGANIZED_LABEL else group.name
            val matching = if (isUnorganized) {
                recipes.filter { it.category.isBlank() }
            } else {
                recipes.filter { it.category.trim().equals(group.name, ignoreCase = true) }
            }.sortedBy { it.title.trim().lowercase(Locale.ROOT) }

            val key = displayName.trim().lowercase(Locale.ROOT)
            if (seenKeys.add(key)) {
                result.add(displayName to matching)
            }
        }

        val ungrouped = recipes.filter { r ->
            val key = r.category.trim().ifBlank { RecipeFilter.UNORGANIZED_LABEL }.lowercase(Locale.ROOT)
            key !in seenKeys
        }
        if (ungrouped.isNotEmpty()) {
            ungrouped
                .groupBy { it.category.trim().ifBlank { RecipeFilter.UNORGANIZED_LABEL } }
                .forEach { (cat, list) ->
                    result.add(cat to list.sortedBy { it.title.trim().lowercase(Locale.ROOT) })
                }
        }

        return result
    }

    private fun writeZipEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun buildContentTypesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
  <Override PartName="/word/numbering.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml"/>
</Types>"""

    private fun buildRootRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

    private fun buildDocumentRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/numbering" Target="numbering.xml"/>
</Relationships>"""

    private fun buildStylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:docDefaults>
    <w:rPrDefault>
      <w:rPr>
        <w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:cs="Calibri"/>
        <w:color w:val="261D1A"/>
        <w:sz w:val="22"/>
        <w:szCs w:val="22"/>
      </w:rPr>
    </w:rPrDefault>
    <w:pPrDefault>
      <w:pPr>
        <w:spacing w:after="100" w:line="276" w:lineRule="auto"/>
      </w:pPr>
    </w:pPrDefault>
  </w:docDefaults>

  <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
    <w:name w:val="Normal"/>
    <w:qFormat/>
  </w:style>

  <w:style w:type="paragraph" w:styleId="Title">
    <w:name w:val="Title"/>
    <w:basedOn w:val="Normal"/>
    <w:qFormat/>
    <w:pPr>
      <w:spacing w:before="0" w:after="80"/>
    </w:pPr>
    <w:rPr>
      <w:b/>
      <w:color w:val="B84A27"/>
      <w:sz w:val="52"/>
      <w:szCs w:val="52"/>
    </w:rPr>
  </w:style>

  <w:style w:type="paragraph" w:styleId="Subtitle">
    <w:name w:val="Subtitle"/>
    <w:basedOn w:val="Normal"/>
    <w:qFormat/>
    <w:pPr>
      <w:spacing w:before="0" w:after="260"/>
    </w:pPr>
    <w:rPr>
      <w:i/>
      <w:color w:val="6B5A53"/>
      <w:sz w:val="21"/>
      <w:szCs w:val="21"/>
    </w:rPr>
  </w:style>

  <w:style w:type="paragraph" w:styleId="Heading1">
    <w:name w:val="heading 1"/>
    <w:basedOn w:val="Normal"/>
    <w:next w:val="Normal"/>
    <w:qFormat/>
    <w:pPr>
      <w:keepNext/>
      <w:pBdr>
        <w:bottom w:val="single" w:sz="8" w:space="4" w:color="D9B7AA"/>
      </w:pBdr>
      <w:spacing w:before="320" w:after="160"/>
      <w:outlineLvl w:val="0"/>
    </w:pPr>
    <w:rPr>
      <w:b/>
      <w:color w:val="B84A27"/>
      <w:sz w:val="36"/>
      <w:szCs w:val="36"/>
    </w:rPr>
  </w:style>

  <w:style w:type="paragraph" w:styleId="Heading2">
    <w:name w:val="heading 2"/>
    <w:basedOn w:val="Normal"/>
    <w:next w:val="Normal"/>
    <w:qFormat/>
    <w:pPr>
      <w:keepNext/>
      <w:spacing w:before="240" w:after="80"/>
      <w:outlineLvl w:val="1"/>
    </w:pPr>
    <w:rPr>
      <w:b/>
      <w:color w:val="261D1A"/>
      <w:sz w:val="28"/>
      <w:szCs w:val="28"/>
    </w:rPr>
  </w:style>

  <w:style w:type="paragraph" w:styleId="Heading3">
    <w:name w:val="heading 3"/>
    <w:basedOn w:val="Normal"/>
    <w:next w:val="Normal"/>
    <w:qFormat/>
    <w:pPr>
      <w:keepNext/>
      <w:spacing w:before="140" w:after="60"/>
      <w:outlineLvl w:val="2"/>
    </w:pPr>
    <w:rPr>
      <w:b/>
      <w:color w:val="7A3A24"/>
      <w:sz w:val="23"/>
      <w:szCs w:val="23"/>
    </w:rPr>
  </w:style>

  <w:style w:type="paragraph" w:styleId="RecipeMeta">
    <w:name w:val="Recipe Meta"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr>
      <w:spacing w:before="0" w:after="100"/>
    </w:pPr>
    <w:rPr>
      <w:i/>
      <w:color w:val="6B5A53"/>
      <w:sz w:val="20"/>
      <w:szCs w:val="20"/>
    </w:rPr>
  </w:style>
</w:styles>"""

    private fun buildNumberingXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:numbering xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:abstractNum w:abstractNumId="0">
    <w:multiLevelType w:val="hybridMultilevel"/>
    <w:lvl w:ilvl="0">
      <w:start w:val="1"/>
      <w:numFmt w:val="bullet"/>
      <w:lvlText w:val="•"/>
      <w:lvlJc w:val="left"/>
      <w:pPr>
        <w:ind w:left="540" w:hanging="270"/>
      </w:pPr>
    </w:lvl>
  </w:abstractNum>

  <w:abstractNum w:abstractNumId="1">
    <w:multiLevelType w:val="hybridMultilevel"/>
    <w:lvl w:ilvl="0">
      <w:start w:val="1"/>
      <w:numFmt w:val="decimal"/>
      <w:lvlText w:val="%1."/>
      <w:lvlJc w:val="left"/>
      <w:pPr>
        <w:ind w:left="540" w:hanging="270"/>
      </w:pPr>
    </w:lvl>
  </w:abstractNum>

  <w:num w:numId="1">
    <w:abstractNumId w:val="0"/>
  </w:num>
  <w:num w:numId="2">
    <w:abstractNumId w:val="1"/>
  </w:num>
</w:numbering>"""

    private fun buildDocumentXml(
        documentTitle: String,
        exportDate: String,
        totalRecipes: Int,
        categories: List<Pair<String, List<Recipe>>>,
    ): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""")
        append("<w:body>")

        // Cover Title & Subtitle (banner ignored on re-import, creates nice cover in Google Docs)
        appendStyledParagraph("Title", documentTitle)
        val recipeNoun = if (totalRecipes == 1) "recipe" else "recipes"
        val catNoun = if (categories.size == 1) "category" else "categories"
        appendStyledParagraph(
            style = "Subtitle",
            text = "Exported $exportDate • $totalRecipes $recipeNoun across ${categories.size} $catNoun",
        )

        categories.forEachIndexed { catIdx, (categoryName, catRecipes) ->
            // Start each new category cleanly on a fresh page after the first category
            appendHeading1(categoryName, pageBreakBefore = catIdx > 0)

            if (catRecipes.isEmpty()) {
                appendStyledParagraph("RecipeMeta", "(No recipes in this category yet)")
                return@forEachIndexed
            }

            catRecipes.forEach { recipe ->
                appendStyledParagraph("Heading2", recipe.title.trim().ifBlank { "Untitled Recipe" })

                val metaParts = buildList {
                    if (recipe.servings.isNotBlank()) add("Serves: ${recipe.servings.trim()}")
                    recipe.prepTimeMinutes?.let { add("Prep: $it min") }
                    recipe.cookTimeMinutes?.let { add("Cook: $it min") }
                    if (recipe.isFavorite) add("★ Favorite")
                }
                if (metaParts.isNotEmpty()) {
                    appendStyledParagraph("RecipeMeta", metaParts.joinToString("  •  "))
                }

                if (recipe.description.isNotBlank()) {
                    appendStyledParagraph("Normal", recipe.description.trim())
                }

                val ingredients = recipe.ingredients
                    .map { it.displayLine().trim() }
                    .filter { it.isNotEmpty() }
                if (ingredients.isNotEmpty()) {
                    appendStyledParagraph("Heading3", "Ingredients")
                    ingredients.forEach { line ->
                        appendListItem(numId = 1, text = line)
                    }
                }

                val steps = recipe.steps
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                if (steps.isNotEmpty()) {
                    appendStyledParagraph("Heading3", "Method")
                    steps.forEach { step ->
                        appendListItem(numId = 2, text = step)
                    }
                }

                val noteLines = recipe.notes
                    .replace("\r\n", "\n")
                    .replace("\r", "\n")
                    .lines()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                if (noteLines.isNotEmpty()) {
                    appendStyledParagraph("Heading3", "Notes")
                    noteLines.forEach { note ->
                        appendStyledParagraph("Normal", note)
                    }
                }
            }
        }

        // Standard Letter/A4-friendly margins (0.85 in)
        append("""<w:sectPr><w:pgSz w:w="12240" w:h="15840"/><w:pgMar w:top="1224" w:right="1224" w:bottom="1224" w:left="1224" w:header="720" w:footer="720" w:gutter="0"/></w:sectPr>""")
        append("</w:body></w:document>")
    }

    private fun StringBuilder.appendHeading1(text: String, pageBreakBefore: Boolean) {
        append("<w:p><w:pPr>")
        append("""<w:pStyle w:val="Heading1"/>""")
        if (pageBreakBefore) {
            append("<w:pageBreakBefore/>")
        }
        append("</w:pPr>")
        appendTextRun(text)
        append("</w:p>")
    }

    private fun StringBuilder.appendStyledParagraph(style: String, text: String) {
        append("<w:p><w:pPr>")
        append("""<w:pStyle w:val="$style"/>""")
        append("</w:pPr>")
        appendTextRun(text)
        append("</w:p>")
    }

    private fun StringBuilder.appendListItem(numId: Int, text: String) {
        append("<w:p><w:pPr>")
        append("""<w:numPr><w:ilvl w:val="0"/><w:numId w:val="$numId"/></w:numPr>""")
        append("""<w:spacing w:after="60" w:line="260" w:lineRule="auto"/>""")
        append("</w:pPr>")
        appendTextRun(text)
        append("</w:p>")
    }

    private fun StringBuilder.appendTextRun(text: String) {
        val clean = sanitizeXmlText(text)
        append("""<w:r><w:t xml:space="preserve">""")
        append(xmlEscape(clean))
        append("</w:t></w:r>")
    }

    private fun sanitizeXmlText(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val code = ch.code
            if (code == 0x09 || code == 0x0A || code == 0x0D || code >= 0x20) {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun xmlEscape(input: String): String {
        val sb = StringBuilder(input.length + 16)
        for (ch in input) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
