package com.recipesnap.app.data.scanner

import com.recipesnap.app.data.gemini.ScanResult
import com.recipesnap.app.data.model.Ingredient
import com.recipesnap.app.data.model.RecipeDraft
import java.util.Locale

data class BatchRecipeImport(
    val sourceLabel: String,
    val drafts: List<RecipeDraft>,
    val skippedHeadings: List<String> = emptyList(),
    val suggestedGroup: String = ""
)

object MultiRecipeDocumentParser {

    private val SECTION_HEADING_RE = Regex(
        """^(?:ingredients?|method|instructions?|directions?|steps?|preparation|components?|sub[\-\s]?recipes?|mise\s+en\s+place(?:\s*\(mep\))?|mep|notes?|tips?|chef(?:'|’)?s?\s+notes?|garnish(?:es)?|assembly|plating|to\s+serve|storage|serving\s+suggestions?)\s*:?$""",
        RegexOption.IGNORE_CASE
    )

    private val NON_RECIPE_HEADING_RE = Regex(
        """^(?:notes?\s+on\b.*|table\s+of\s+contents|contents|index|references?|appendix|readme|overview|about\s+this\s+document).*$""",
        RegexOption.IGNORE_CASE
    )

    private val RECIPE_PREFIX_RE = Regex(
        """^recipe\s+\d+\s*[:\-–—]\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val YIELD_IN_TITLE_RE = Regex(
        """\s*\(\s*(?:yield|serves?|makes)\s*[:\-]?\s*([^)]+?)\s*\)\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val DIVIDER_RE = Regex("""^[-=*_]{3,}$""")

    private val PLAIN_ANCHOR_HEADER_RE = Regex(
        """^(?:ingredients?|method|instructions?|directions?|components?|mise\s+en\s+place(?:\s*\(mep\))?)\s*:?$""",
        RegexOption.IGNORE_CASE
    )

    private val SUB_COMPONENT_LABEL_RE = Regex(
        """^(?:for\s+the\b.+|poolish|sponge|levain|starter|bread\s+dough|dough|filling|glaze|topping|frosting|icing|crust|batter|base|garnish|assembly|sauce|dressing)\s*:$""",
        RegexOption.IGNORE_CASE
    )

    private val FILE_REFERENCE_RE = Regex(
        """\b\S+\.(?:pdf|docx?|xlsx?|pptx?|txt)\b""",
        RegexOption.IGNORE_CASE
    )

    private val CATEGORY_CONTAINER_WORDS = setOf(
        "purees", "purées", "curds", "butters", "dairy", "emulsions", "seasonings",
        "powders", "baking", "pastry", "sauces", "dressings", "oils", "stocks",
        "desserts", "ice creams", "sweets", "mains", "starters", "tasting",
        "crackers", "breads", "canapes", "canapés", "soups", "salads", "pasta",
        "components", "bases", "breakfast", "dinner", "lunch", "sides", "drinks"
    )

    private data class CandidateChunk(
        val rawTitle: String,
        val parentContext: String?,
        val categoryHint: String?,
        val bodyBlocks: List<StructuredDocBlock>
    )

    fun parseStructuredBlocks(
        blocks: List<StructuredDocBlock>,
        sourceLabel: String = "Document"
    ): BatchRecipeImport {
        if (blocks.isEmpty()) {
            return BatchRecipeImport(
                sourceLabel = sourceLabel,
                drafts = emptyList(),
                suggestedGroup = suggestGroupFromSourceName(sourceLabel)
            )
        }

        val hasStructuredHeadings = blocks.any { it.headingLevel != null }
        val candidates = if (hasStructuredHeadings) {
            splitByStructuredHeadings(blocks)
        } else {
            splitPlainTextBlocks(blocks)
        }

        val drafts = mutableListOf<RecipeDraft>()
        val skipped = mutableListOf<String>()
        val defaultGroupHint = suggestGroupFromSourceName(sourceLabel)

        for (chunk in candidates) {
            if (isNonRecipeSection(chunk.rawTitle, chunk.bodyBlocks)) {
                skipped.add(chunk.rawTitle)
                continue
            }

            val draft = buildRecipeDraft(chunk, defaultGroupHint)
            if (draft != null) {
                drafts.add(draft)
            } else if (chunk.rawTitle.isNotBlank()) {
                skipped.add(chunk.rawTitle)
            }
        }

        return BatchRecipeImport(
            sourceLabel = sourceLabel,
            drafts = drafts,
            skippedHeadings = skipped,
            suggestedGroup = defaultGroupHint
        )
    }

    fun parsePlainText(
        rawText: String,
        sourceLabel: String = "Document"
    ): BatchRecipeImport {
        val blocks = DocxStructuredExtractor.extractBlocksFromText(rawText)
        return parseStructuredBlocks(blocks, sourceLabel)
    }

    fun mergeDrafts(base: RecipeDraft, addition: RecipeDraft): RecipeDraft {
        val mergedIngredients = buildList {
            addAll(base.ingredients)
            if (addition.ingredients.isNotEmpty()) {
                if (addition.title.isNotBlank()) {
                    add(Ingredient(quantity = "", name = "— ${addition.title} —"))
                }
                addAll(addition.ingredients)
            }
        }
        val mergedSteps = buildList {
            addAll(base.steps)
            if (addition.steps.isNotEmpty()) {
                addition.steps.forEachIndexed { idx, step ->
                    val prefixed = if (idx == 0 && addition.title.isNotBlank() && !step.startsWith(addition.title, ignoreCase = true)) {
                        "${addition.title}: $step"
                    } else {
                        step
                    }
                    add(prefixed)
                }
            }
        }
        val mergedNotes = listOf(base.notes, addition.notes)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString("\n")
        return base.copy(
            servings = base.servings.ifBlank { addition.servings },
            ingredients = mergedIngredients,
            steps = mergedSteps,
            notes = mergedNotes
        )
    }

    private fun splitByStructuredHeadings(blocks: List<StructuredDocBlock>): List<CandidateChunk> {
        val chunks = mutableListOf<CandidateChunk>()
        val containerStack = mutableListOf<Pair<Int, String>>()

        var currentTitle: String? = null
        var currentLevel: Int? = null
        var currentParent: String? = null
        var currentCategoryHint: String? = null
        val currentBody = mutableListOf<StructuredDocBlock>()

        fun flushCurrent() {
            val title = currentTitle ?: return
            if (currentBody.isNotEmpty()) {
                chunks.add(
                    CandidateChunk(
                        rawTitle = title,
                        parentContext = currentParent,
                        categoryHint = currentCategoryHint,
                        bodyBlocks = currentBody.toList()
                    )
                )
            }
            currentTitle = null
            currentLevel = null
            currentParent = null
            currentCategoryHint = null
            currentBody.clear()
        }

        for (i in blocks.indices) {
            val block = blocks[i]
            val level = block.headingLevel

            if (level == null) {
                if (currentTitle != null) {
                    currentBody.add(block)
                }
                continue
            }

            if (SECTION_HEADING_RE.matches(block.text)) {
                if (currentTitle != null) {
                    currentBody.add(block)
                }
                continue
            }

            // If we are inside an active recipe and hit a deeper heading (e.g., Heading2 "Lovage Sauce"
            // or Heading3 "Kale Vinaigrette" under Title "Tuna Tartare"), keep it inside that recipe!
            val activeLevel = currentLevel
            if (activeLevel != null && level > activeLevel) {
                currentBody.add(block)
                continue
            }

            // Same or higher heading level -> finalize any active recipe first.
            flushCurrent()

            // Pop containers at or deeper than this heading level.
            while (containerStack.isNotEmpty() && containerStack.last().first >= level) {
                containerStack.removeAt(containerStack.lastIndex)
            }

            // Look ahead: does this heading directly own recipe body content, or is it purely a
            // container/banner grouping deeper recipe headings?
            val isLeadingCookbookBanner = i == 0 && level == 0 &&
                (block.text.contains("cookbook", ignoreCase = true) ||
                    block.text.contains("compendium", ignoreCase = true) ||
                    !headingDirectlyOwnsContent(blocks, i, level))
            if (isLeadingCookbookBanner) {
                continue
            }

            val ownsDirectContent = headingDirectlyOwnsContent(blocks, i, level)

            if (!ownsDirectContent) {
                // Document banner at index 0 (level 0) is ignored; other containers provide category/parent context.
                val isLeadingDocBanner = i == 0 && level == 0
                if (!isLeadingDocBanner) {
                    containerStack.add(level to block.text)
                }
                continue
            }

            // This heading starts a real recipe section!
            val topContainer = containerStack.lastOrNull()
            val explicitCategory = containerStack
                .asReversed()
                .firstOrNull { (containerLevel, text) ->
                    isLikelyCategoryContainer(text) || (containerLevel == 1 && level >= 2)
                }?.second
            val isUnorganizedContainer =
                explicitCategory.equals("Unorganized", ignoreCase = true) ||
                    explicitCategory.equals("Uncategorized", ignoreCase = true)
            val categoryHint = if (isUnorganizedContainer) "" else explicitCategory
            val parentDishContext = topContainer?.second?.takeUnless {
                it == explicitCategory || isLikelyCategoryContainer(it)
            }

            currentTitle = block.text
            currentLevel = level
            currentParent = parentDishContext
            currentCategoryHint = categoryHint
        }

        flushCurrent()
        return chunks
    }

    /**
     * Returns true if the heading at [headingIndex] has direct content (normal paragraphs,
     * list items, or recognized section headings like Ingredients/Method/Components/MEP)
     * before the next non-section heading.
     */
    private fun headingDirectlyOwnsContent(
        blocks: List<StructuredDocBlock>,
        headingIndex: Int,
        headingLevel: Int
    ): Boolean {
        for (j in (headingIndex + 1) until blocks.size) {
            val next = blocks[j]
            val nextLevel = next.headingLevel
            if (nextLevel == null) {
                return true
            }
            if (SECTION_HEADING_RE.matches(next.text)) {
                return true
            }
            // Hit another non-section heading before seeing any content:
            // if it's deeper, current heading is a container; if same/higher, current heading was empty.
            return false
        }
        return false
    }

    private fun splitPlainTextBlocks(blocks: List<StructuredDocBlock>): List<CandidateChunk> {
        // 1. Check explicit dividers (---, ===, ***)
        val dividerIndices = blocks.indices.filter { DIVIDER_RE.matches(blocks[it].text) }
        if (dividerIndices.isNotEmpty()) {
            val chunks = mutableListOf<CandidateChunk>()
            var start = 0
            for (divIdx in dividerIndices + blocks.size) {
                val slice = blocks.subList(start, divIdx).filter { !DIVIDER_RE.matches(it.text) }
                if (slice.size >= 2) {
                    chunks.add(
                        CandidateChunk(
                            rawTitle = slice.first().text,
                            parentContext = null,
                            categoryHint = null,
                            bodyBlocks = slice.drop(1)
                        )
                    )
                }
                start = divIdx + 1
            }
            if (chunks.size >= 2) return chunks
        }

        // 2. Look for repeated "<Recipe Title>\nIngredients|Method|Components|MEP" anchors
        val recipeStartIndices = mutableListOf<Int>()
        for (i in 1 until blocks.size) {
            val curr = blocks[i]
            val prev = blocks[i - 1]
            if (PLAIN_ANCHOR_HEADER_RE.matches(curr.text) &&
                !prev.isListItem &&
                !PLAIN_ANCHOR_HEADER_RE.matches(prev.text) &&
                !SECTION_HEADING_RE.matches(prev.text) &&
                !SUB_COMPONENT_LABEL_RE.matches(prev.text) &&
                prev.text.length in 3..95 &&
                !prev.text.endsWith(".")
            ) {
                val titleIdx = i - 1
                // Don't split if this anchor is just the Method following the same recipe's Ingredients
                val lastStart = recipeStartIndices.lastOrNull()
                val alreadyHasHeaderInCurrent = lastStart != null &&
                    (lastStart until titleIdx).none { blocks[it].text.equals(prev.text, ignoreCase = true) }
                val prevLooksLikeTitle = !OfflineRecipeParser.looksLikeMeasurementLine(prev.text) &&
                    prev.text.split(' ').size <= 12
                if (prevLooksLikeTitle && (lastStart == null || titleIdx - lastStart >= 2) && alreadyHasHeaderInCurrent || lastStart == null && prevLooksLikeTitle) {
                    recipeStartIndices.add(titleIdx)
                }
            }
        }

        if (recipeStartIndices.size < 2) {
            return emptyList()
        }

        val chunks = mutableListOf<CandidateChunk>()
        for (k in recipeStartIndices.indices) {
            val start = recipeStartIndices[k]
            val end = if (k + 1 < recipeStartIndices.size) recipeStartIndices[k + 1] else blocks.size
            val slice = blocks.subList(start, end)
            if (slice.size >= 2) {
                chunks.add(
                    CandidateChunk(
                        rawTitle = slice.first().text,
                        parentContext = null,
                        categoryHint = null,
                        bodyBlocks = slice.drop(1)
                    )
                )
            }
        }
        return chunks
    }

    private fun isNonRecipeSection(title: String, bodyBlocks: List<StructuredDocBlock>): Boolean {
        if (NON_RECIPE_HEADING_RE.matches(title.trim())) return true
        val nonEmptyBody = bodyBlocks.filter { it.text.isNotBlank() }
        if (nonEmptyBody.isEmpty()) return true
        if (nonEmptyBody.size == 1 &&
            nonEmptyBody.first().text.trim().startsWith("(No recipes", ignoreCase = true)
        ) {
            return true
        }
        val fileRefCount = nonEmptyBody.count { FILE_REFERENCE_RE.containsMatchIn(it.text) }
        if (fileRefCount >= 2 && fileRefCount * 2 >= nonEmptyBody.size) {
            return true
        }
        return false
    }

    private fun isLikelyCategoryContainer(heading: String): Boolean {
        val lower = heading.trim().lowercase(Locale.ROOT)
        if (lower.contains("(") || lower.length > 42) return false
        val tokens = lower.split(Regex("""[\s,&/\-]+""")).filter { it.isNotBlank() }
        return tokens.any { it in CATEGORY_CONTAINER_WORDS }
    }

    private fun buildRecipeDraft(
        chunk: CandidateChunk,
        defaultGroupHint: String
    ): RecipeDraft? {
        var cleanTitle = chunk.rawTitle.trim()
        var extractedYield = ""
        var extractedPrepMin: Int? = null
        var extractedCookMin: Int? = null

        YIELD_IN_TITLE_RE.find(cleanTitle)?.let { match ->
            extractedYield = match.groupValues[1].trim()
            cleanTitle = cleanTitle.removeRange(match.range).trim()
        }
        RECIPE_PREFIX_RE.matchEntire(cleanTitle)?.let { match ->
            cleanTitle = match.groupValues[1].trim()
        }

        // Format body blocks cleanly so OfflineRecipeParser preserves sub-headings & sections
        val formattedText = buildString {
            appendLine("Title: $cleanTitle")
            var currentSubHeading: String? = null
            var inExplicitSection = false
            for (block in chunk.bodyBlocks) {
                val text = block.text.trim()
                if (text.isEmpty()) continue
                val level = block.headingLevel
                if (level == null && !block.isListItem && !inExplicitSection && isCookbookMetaLine(text)) {
                    extractMetaFields(text).let { (servings, prep, cook) ->
                        if (extractedYield.isBlank() && servings.isNotBlank()) extractedYield = servings
                        if (extractedPrepMin == null && prep != null) extractedPrepMin = prep
                        if (extractedCookMin == null && cook != null) extractedCookMin = cook
                    }
                    continue
                }
                when {
                    level != null && SECTION_HEADING_RE.matches(text) -> {
                        currentSubHeading = null
                        inExplicitSection = true
                        appendLine(text)
                    }
                    level != null -> {
                        // Sub-recipe heading inside a larger dish (e.g., "Kale Vinaigrette", "Lovage Sauce")
                        currentSubHeading = text
                        inExplicitSection = true
                        appendLine("Ingredients")
                        appendLine("— $text —")
                    }
                    block.isListItem -> {
                        if (!inExplicitSection) {
                            appendLine("Ingredients")
                            inExplicitSection = true
                        }
                        appendLine("* $text")
                    }
                    else -> {
                        if (SECTION_HEADING_RE.matches(text)) {
                            inExplicitSection = true
                            appendLine(text)
                        } else if (currentSubHeading != null && text.startsWith("Method:", ignoreCase = true)) {
                            val methodBody = text.substringAfter(":").trim()
                            inExplicitSection = true
                            appendLine("Method")
                            if (methodBody.isNotEmpty()) {
                                appendLine("$currentSubHeading: $methodBody")
                            }
                        } else {
                            if (text.startsWith("Method:", ignoreCase = true)) {
                                inExplicitSection = true
                            }
                            appendLine(text)
                        }
                    }
                }
            }
        }

        val parsed = OfflineRecipeParser.parse(formattedText, sourceImagePath = null)
        val draft = (parsed as? ScanResult.Success)?.draft ?: return null

        val resolvedCategory = when {
            chunk.categoryHint != null -> chunk.categoryHint.trim()
            defaultGroupHint.isNotBlank() -> defaultGroupHint
            draft.category.isNotBlank() -> draft.category
            else -> ""
        }

        val resolvedNotes = buildString {
            if (!chunk.parentContext.isNullOrBlank()) {
                append("From: ${chunk.parentContext.trim()}")
            }
            if (draft.notes.isNotBlank()) {
                if (isNotEmpty()) append("\n")
                append(draft.notes.trim())
            }
        }

        return draft.copy(
            title = cleanTitle.ifBlank { draft.title },
            servings = extractedYield.ifBlank { draft.servings },
            prepTimeMinutes = extractedPrepMin?.toString()?.ifBlank { draft.prepTimeMinutes } ?: draft.prepTimeMinutes,
            cookTimeMinutes = extractedCookMin?.toString()?.ifBlank { draft.cookTimeMinutes } ?: draft.cookTimeMinutes,
            category = resolvedCategory,
            notes = resolvedNotes
        )
    }

    private fun isCookbookMetaLine(line: String): Boolean {
        return line.contains("Serves:", ignoreCase = true) ||
            line.contains("Prep:", ignoreCase = true) ||
            line.contains("Cook:", ignoreCase = true) ||
            line.contains("★ Favorite", ignoreCase = true)
    }

    private fun extractMetaFields(line: String): Triple<String, Int?, Int?> {
        var servings = ""
        var prep: Int? = null
        var cook: Int? = null
        line.split('•').map { it.trim() }.forEach { part ->
            when {
                part.startsWith("Serves:", ignoreCase = true) ->
                    servings = part.substringAfter(":").trim()
                part.startsWith("Prep:", ignoreCase = true) ->
                    prep = Regex("""(\d+)""").find(part)?.groupValues?.get(1)?.toIntOrNull()
                part.startsWith("Cook:", ignoreCase = true) ->
                    cook = Regex("""(\d+)""").find(part)?.groupValues?.get(1)?.toIntOrNull()
            }
        }
        return Triple(servings, prep, cook)
    }

    internal fun suggestGroupFromSourceName(sourceLabel: String): String {
        val base = sourceLabel
            .substringBeforeLast('.')
            .replace(Regex("""^recipes?\s*[-–—:]\s*""", RegexOption.IGNORE_CASE), "")
            .trim()
        if (base.isBlank() ||
            base.equals("recipe", ignoreCase = true) ||
            base.equals("document", ignoreCase = true) ||
            base.contains("cookbook", ignoreCase = true) ||
            base.startsWith("snaprecipe", ignoreCase = true)
        ) {
            return ""
        }
        val lower = base.lowercase(Locale.ROOT)
        return when {
            lower.contains("sauce") || lower.contains("dressing") || lower.contains("stock") -> "Sauces"
            lower.contains("dessert") || lower.contains("ice cream") || lower.contains("sweet") -> "Dessert"
            lower.contains("pastry") || lower.contains("baking") || lower.contains("cracker") -> "Pastry"
            lower.contains("main") || lower.contains("starter") || lower.contains("tasting") -> "Mains"
            lower.contains("puree") || lower.contains("curd") || lower.contains("butter") || lower.contains("seasoning") -> "Purees & Prep"
            base.length <= 28 -> base
            else -> ""
        }
    }
}
