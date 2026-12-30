package com.recipesnap.app.data.scanner

import com.recipesnap.app.data.gemini.ScanResult
import com.recipesnap.app.data.model.Ingredient
import com.recipesnap.app.data.model.RecipeDraft
import java.util.Locale

object OfflineRecipeParser {
    private enum class Section {
        NONE,
        TITLE,
        INGREDIENTS,
        METHOD,
        NOTES
    }

    private val TITLE_HEADER_RE = Regex(
        """^(?:title|recipe|dish)\s*[:\-]\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val INLINE_TITLE_RE = Regex(
        """^(?:title|recipe|dish)\s*[:\-]\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val INGREDIENT_HEADER_RE = Regex(
        """^(?:ingredients?|what you(?:'|’)?ll need|shopping list|you(?:'|’)?ll need|components?|sub[\-\s]?recipes?|mise\s+en\s+place(?:\s*\(mep\))?|mep|for the [\w\s]{2,30})[:\s]*$""",
        RegexOption.IGNORE_CASE
    )
    private val METHOD_HEADER_RE = Regex(
        """^(?:method|instructions?|directions?|steps?|preparation|how to make(?: it)?|to make)[:\s]*$""",
        RegexOption.IGNORE_CASE
    )
    private val INLINE_METHOD_RE = Regex(
        """^(?:method|instructions?|directions?|preparation)\s*[:\-]\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val NOTES_HEADER_RE = Regex(
        """^(?:notes?|tips?|chef(?:'|’)?s? notes?|storage|serving suggestion)[:\s]*$""",
        RegexOption.IGNORE_CASE
    )
    private val META_SKIP_RE = Regex(
        """^(?:(?:serves?|servings?|yield|makes)\s*[:\-]?\s*\d+.*|(?:prep|cook|total|baking)\s+time\s*[:\-]?\s*.+|(?:prep|cook|total|ready in)\s*[:\-]\s*\d+.*)$""",
        RegexOption.IGNORE_CASE
    )
    private val BULLET_PREFIX_RE = Regex("""^[•\-*·▪▫‣◦]+\s*""")
    private val STEP_NUMBER_PREFIX_RE = Regex(
        """^(?:step\s+)?\d+\s*[.):\-]\s*""",
        RegexOption.IGNORE_CASE
    )

    private const val UNIT_TOKENS =
        """(?:grams?|g|kg|kilograms?|mg|ml|millilit(?:re|er)s?|l|lit(?:re|er)s?|oz|ounces?|lbs?|pounds?|cups?|tbsp|tbs|tablespoons?|tsp|teaspoons?|cloves?|pinch(?:es)?|dash(?:es)?|slices?|tins?|cans?|sheets?|sprigs?|bunch(?:es)?|stalks?|sticks?|handfuls?|pods?|packets?|packs?|jars?|bottles?|drops?|cm|mm|inches?|in|heads?|bulbs?|ears?|fillets?|rashers?)"""

    private val LEADING_QTY_WITH_UNIT_RE = Regex(
        """^((?:\d+\s+\d+/\d+|\d+/\d+|\d+(?:[.,]\d+)?|[¼½¾⅓⅔⅛⅜⅝⅞⅕⅖⅗⅘⅙⅚])(?:\s*[–\-to]+\s*(?:\d+\s+\d+/\d+|\d+/\d+|\d+(?:[.,]\d+)?|[¼½¾⅓⅔⅛⅜⅝⅞⅕]))?(?:\s*(?:heaped|level|packed|rounded|scant|generous|large|medium|small))?\s*$UNIT_TOKENS\.?)\s+(?:of\s+)?(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val LEADING_COUNT_ONLY_RE = Regex(
        """^((?:\d+\s+\d+/\d+|\d+/\d+|\d+(?:[.,]\d+)?|[¼½¾⅓⅔⅛⅜⅝⅞⅕])(?:\s*[–\-]\s*(?:\d+(?:[.,]\d+)?|\d+/\d+))?)\s+([a-zA-Z].+)$"""
    )
    private val TRAILING_QTY_WITH_UNIT_RE = Regex(
        """^([a-zA-Z][^\d]{1,60}?)(?:\s*[:\-–—,]\s*|\s+)((?:\d+\s+\d+/\d+|\d+/\d+|\d+(?:[.,]\d+)?|[¼½¾⅓⅔⅛⅜⅝⅞⅕])(?:\s*[–\-to]+\s*(?:\d+\s+\d+/\d+|\d+/\d+|\d+(?:[.,]\d+)?|[¼½¾⅓⅔⅛⅜⅝⅞⅕]))?\s*$UNIT_TOKENS\.?)$""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_COUNT_RE = Regex(
        """^([a-zA-Z][^\d]{1,60}?)(?:\s*(?:[x×]|[:\-–—])\s*|\s*\(\s*)(\d+(?:\s+\d+/\d+|/\d+|[.,]\d+)?|[¼½¾⅓⅔⅛⅜⅝⅞⅕])\s*\)?$""",
        RegexOption.IGNORE_CASE
    )
    private val HANDWRITING_LEADING_ONE_UNIT_RE = Regex(
        """^([lI|])\s*($UNIT_TOKENS\b)""",
        RegexOption.IGNORE_CASE
    )
    private val HANDWRITING_LEADING_ONE_SPACE_UNIT_RE = Regex(
        """^([lI|])\s+($UNIT_TOKENS\b)""",
        RegexOption.IGNORE_CASE
    )
    private val HANDWRITING_DIGIT_ZERO_RE = Regex(
        """(\d)[Oo](?=[\dOo]*(?:\s*$UNIT_TOKENS\b|\s|$))"""
    )
    private val HANDWRITING_LEADING_L_DIGITS_RE = Regex(
        """^([lI|])([0-9Oo]{1,3})(?=\s*$UNIT_TOKENS\b)"""
    )
    private val SPACED_FRACTION_RE = Regex("""(\d)\s*/\s*(\d)""")
    private val COOKING_VERB_RE = Regex(
        """\b(?:preheat|bake|whisk|fold|simmer|stir|mix|roast|boil|chop|slice|melt|pour|heat|cool|serve|toss|knead|chill|spread|cook|fry|saut[eé]|drizzle|brush|roll|whip|beat|season|drain|combine|place|transfer|rub|dust|glaze|proof|blind-bake|refrigerate|pan-fry|swirl|minutes?|mins?|°c|°f|oven|saucepan|skillet|tray)\b""",
        RegexOption.IGNORE_CASE
    )

    internal fun looksLikeMeasurementLine(line: String): Boolean =
        hasQuantityExpression(cleanBullet(line))

    fun parse(rawText: String, sourceImagePath: String? = null): ScanResult {
        val lines = rawText
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .lines()
            .map { normalizeHandwrittenOcrLine(it.trim().replace(Regex("""\s+"""), " ")) }
            .filter { it.isNotEmpty() }

        if (lines.isEmpty()) {
            return ScanResult.NotARecipe(
                "No readable recipe text was found. Try moving closer or picking a clearer photo."
            )
        }

        var title = ""
        val ingredientLines = mutableListOf<String>()
        val stepLines = mutableListOf<String>()
        val noteLines = mutableListOf<String>()
        var section = Section.NONE

        for (rawLine in lines) {
            val inlineTitle = INLINE_TITLE_RE.matchEntire(rawLine)
            val inlineMethod = INLINE_METHOD_RE.matchEntire(rawLine)
            when {
                inlineTitle != null -> {
                    if (title.isBlank()) {
                        title = inlineTitle.groupValues[1].trim()
                    }
                    section = Section.TITLE
                }
                inlineMethod != null -> {
                    section = Section.METHOD
                    val body = stripStepNumber(inlineMethod.groupValues[1].trim())
                    if (body.isNotEmpty()) {
                        stepLines.add(body)
                    }
                }
                TITLE_HEADER_RE.matches(rawLine) -> section = Section.TITLE
                INGREDIENT_HEADER_RE.matches(rawLine) -> section = Section.INGREDIENTS
                METHOD_HEADER_RE.matches(rawLine) -> section = Section.METHOD
                NOTES_HEADER_RE.matches(rawLine) -> section = Section.NOTES
                META_SKIP_RE.matches(rawLine) && section != Section.METHOD -> Unit
                else -> when (section) {
                    Section.TITLE -> {
                        if (title.isBlank() &&
                            rawLine.length <= 90 &&
                            !hasQuantityExpression(cleanBullet(rawLine))
                        ) {
                            title = cleanLine(rawLine)
                            section = Section.NONE
                        } else {
                            classifyUnsectionedLine(rawLine, ingredientLines, stepLines) { candidate ->
                                if (title.isBlank()) title = candidate
                            }
                        }
                    }
                    Section.INGREDIENTS -> {
                        if (STEP_NUMBER_PREFIX_RE.containsMatchIn(rawLine) &&
                            COOKING_VERB_RE.containsMatchIn(rawLine) &&
                            rawLine.split(' ').size >= 6
                        ) {
                            section = Section.METHOD
                            stepLines.add(stripStepNumber(rawLine))
                        } else {
                            ingredientLines.add(cleanBullet(rawLine))
                        }
                    }
                    Section.METHOD -> {
                        val cleaned = stripStepNumber(rawLine)
                        if (cleaned.isNotEmpty()) {
                            stepLines.add(cleaned)
                        }
                    }
                    Section.NOTES -> {
                        noteLines.add(cleanBullet(rawLine))
                    }
                    Section.NONE -> {
                        classifyUnsectionedLine(rawLine, ingredientLines, stepLines) { candidate ->
                            if (title.isBlank()) title = candidate
                        }
                    }
                }
            }
        }

        val ingredients = ingredientLines
            .map { splitIngredient(it) }
            .filter { !(it.name.isBlank() && it.quantity.isBlank()) }
        val steps = mergeOrSplitSteps(stepLines)

        if (ingredients.isEmpty() && steps.isEmpty()) {
            return ScanResult.NotARecipe(
                "Couldn't spot any recipe items in that text. Try a clearer photo or scan."
            )
        }

        val resolvedTitle = title.ifBlank {
            lines.firstOrNull { candidate ->
                val cleaned = cleanBullet(candidate)
                !INGREDIENT_HEADER_RE.matches(candidate) &&
                    !METHOD_HEADER_RE.matches(candidate) &&
                    !META_SKIP_RE.matches(candidate) &&
                    !hasQuantityExpression(cleaned) &&
                    candidate.length in 3..80
            }?.let { cleanLine(it) } ?: "Scanned Recipe"
        }

        val draft = ScannedTextNormalizer.normalizeDraft(
            RecipeDraft(
                title = resolvedTitle,
                category = "",
                ingredients = ingredients,
                steps = steps,
                notes = noteLines.joinToString("\n").trim(),
                sourceImagePath = sourceImagePath
            )
        )
        return ScanResult.Success(draft)
    }

    internal fun normalizeHandwrittenOcrLine(line: String): String {
        if (line.isEmpty()) return line
        var normalized = SPACED_FRACTION_RE.replace(line, "$1/$2")
        normalized = HANDWRITING_LEADING_L_DIGITS_RE.replace(normalized) { match ->
            "1" + match.groupValues[2].replace('O', '0').replace('o', '0')
        }
        normalized = HANDWRITING_LEADING_ONE_SPACE_UNIT_RE.replace(normalized, "1 $2")
        normalized = HANDWRITING_LEADING_ONE_UNIT_RE.replace(normalized, "1$2")
        repeat(3) {
            normalized = HANDWRITING_DIGIT_ZERO_RE.replace(normalized, "$10")
        }
        return normalized.trim()
    }

    fun splitIngredient(rawLine: String): Ingredient {
        val line = normalizeHandwrittenOcrLine(cleanBullet(rawLine)).trim()
        if (line.isEmpty()) {
            return Ingredient(quantity = "", name = "")
        }

        LEADING_QTY_WITH_UNIT_RE.matchEntire(line)?.let { match ->
            val qty = match.groupValues[1].trim()
            val name = match.groupValues[2].trim().trimStart(',', '-', '–', '—', ':').trim()
            if (name.isNotEmpty()) {
                return Ingredient(quantity = qty, name = name)
            }
        }

        LEADING_COUNT_ONLY_RE.matchEntire(line)?.let { match ->
            val qty = match.groupValues[1].trim()
            val name = match.groupValues[2].trim().trimStart(',', '-', '–', '—', ':').trim()
            if (name.isNotEmpty()) {
                return Ingredient(quantity = qty, name = name)
            }
        }

        TRAILING_QTY_WITH_UNIT_RE.matchEntire(line)?.let { match ->
            val name = match.groupValues[1].trim().trimEnd(',', '-', '–', '—', ':').trim()
            val qty = match.groupValues[2].trim()
            if (name.isNotEmpty() && qty.isNotEmpty()) {
                return Ingredient(quantity = qty, name = name)
            }
        }

        TRAILING_COUNT_RE.matchEntire(line)?.let { match ->
            val name = match.groupValues[1].trim().trimEnd(',', '-', '–', '—', ':').trim()
            val qty = match.groupValues[2].trim()
            if (name.isNotEmpty() && qty.isNotEmpty()) {
                return Ingredient(quantity = qty, name = name)
            }
        }

        return Ingredient(quantity = "", name = line)
    }

    fun inferCategory(
        title: String,
        ingredients: List<Ingredient>,
        steps: List<String>
    ): String {
        val haystack = buildString {
            append(title.lowercase(Locale.ROOT))
            append(' ')
            ingredients.forEach { ingredient ->
                append(ingredient.name.lowercase(Locale.ROOT))
                append(' ')
            }
        }

        if (Regex("""\b(pastry|puff pastry|shortcrust|galette|croissant|tart|pie|brioche|danish|choux|eclair|rhubarb)\b""").containsMatchIn(haystack)) {
            return "Pastry"
        }
        if (Regex("""\b(cake|brownie|cookie|biscuit|shortbread|pudding|mousse|crumble|cheesecake|tiramisu|ice cream|sorbet|fudge|meringue|pavlova|dessert)\b""").containsMatchIn(haystack)) {
            return "Dessert"
        }
        if (Regex("""\b(pasta|spaghetti|rigatoni|penne|tagliatelle|lasagne|lasagna|gnocchi|ravioli|risotto|noodles?|ramen|udon|macaroni)\b""").containsMatchIn(haystack)) {
            return "Pasta"
        }
        if (Regex("""\b(soup|broth|chowder|bisque|velout[eé]|minestrone|gazpacho|stew)\b""").containsMatchIn(haystack)) {
            return "Soup"
        }
        if (Regex("""\b(bread|sourdough|focaccia|loaf|bun|roll|scone|muffin|bagel|ciabatta)\b""").containsMatchIn(haystack)) {
            return "Baking"
        }
        if (Regex("""\b(pancake|waffle|granola|porridge|oatmeal|omelette|frittata|shakshuka|french toast|breakfast|brunch)\b""").containsMatchIn(haystack)) {
            return "Breakfast"
        }
        if (Regex("""\b(salad|slaw|coleslaw|tabbouleh|fattoush|vinaigrette)\b""").containsMatchIn(haystack)) {
            return "Salads"
        }
        if (Regex("""\b(chicken|beef|pork|lamb|salmon|cod|prawn|shrimp|steak|curry|taco|burger|roast|casserole|stir-fry)\b""").containsMatchIn(haystack)) {
            return "Dinner"
        }
        if (steps.isNotEmpty() &&
            Regex("""\b(bake|oven)\b""").containsMatchIn(steps.joinToString(" ").lowercase(Locale.ROOT))
        ) {
            return "Baking"
        }
        return ""
    }

    private fun hasQuantityExpression(cleaned: String): Boolean {
        return LEADING_QTY_WITH_UNIT_RE.matches(cleaned) ||
            LEADING_COUNT_ONLY_RE.matches(cleaned) ||
            TRAILING_QTY_WITH_UNIT_RE.matches(cleaned) ||
            TRAILING_COUNT_RE.matches(cleaned)
    }

    private fun classifyUnsectionedLine(
        rawLine: String,
        ingredientLines: MutableList<String>,
        stepLines: MutableList<String>,
        onTitleCandidate: (String) -> Unit
    ) {
        val cleaned = cleanBullet(rawLine)
        val wordCount = cleaned.split(' ').size
        val hasQty = hasQuantityExpression(cleaned)
        val isNumberedStep = STEP_NUMBER_PREFIX_RE.containsMatchIn(rawLine)
        val hasVerb = COOKING_VERB_RE.containsMatchIn(cleaned)

        if (isNumberedStep && (wordCount >= 4 || hasVerb)) {
            stepLines.add(stripStepNumber(rawLine))
            return
        }
        if (hasQty && wordCount <= 12 && !cleaned.endsWith('.')) {
            ingredientLines.add(cleaned)
            return
        }
        if (hasVerb && wordCount >= 5) {
            stepLines.add(stripStepNumber(rawLine))
            return
        }
        if (ingredientLines.isEmpty() && stepLines.isEmpty() && wordCount in 1..8 && !cleaned.endsWith('.')) {
            onTitleCandidate(cleanLine(rawLine))
            return
        }
        if (wordCount >= 7) {
            stepLines.add(stripStepNumber(rawLine))
        } else {
            ingredientLines.add(cleaned)
        }
    }

    private fun mergeOrSplitSteps(rawSteps: List<String>): List<String> {
        if (rawSteps.isEmpty()) return emptyList()
        val merged = mutableListOf<String>()
        for (line in rawSteps) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val prev = merged.lastOrNull()
            if (prev != null &&
                !prev.endsWith('.') &&
                !prev.endsWith('!') &&
                trimmed.first().isLowerCase()
            ) {
                merged[merged.lastIndex] = "$prev $trimmed"
            } else {
                merged.add(trimmed)
            }
        }
        return merged
    }

    private fun cleanBullet(line: String): String {
        return BULLET_PREFIX_RE.replace(line, "").trim()
    }

    private fun stripStepNumber(line: String): String {
        return STEP_NUMBER_PREFIX_RE.replace(cleanBullet(line), "").trim()
    }

    private fun cleanLine(line: String): String {
        return cleanBullet(line).trim().trimEnd(':')
    }
}
