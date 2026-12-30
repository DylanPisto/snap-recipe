package com.recipesnap.app.data.scanner

import java.util.Locale
import kotlin.math.max

enum class RecipeBlockKind {
    TITLE,
    INGREDIENT,
    METHOD,
    OTHER
}

data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float
        get() = (right - left).coerceAtLeast(0f)

    val height: Float
        get() = (bottom - top).coerceAtLeast(0f)

    val centerX: Float
        get() = (left + right) * 0.5f

    val centerY: Float
        get() = (top + bottom) * 0.5f

    fun containsCenterOf(other: NormalizedRect): Boolean {
        return other.centerX in left..right && other.centerY in top..bottom
    }
}

data class ViewportRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

data class RawOcrLine(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
)

data class DetectedRecipeBlock(
    val text: String,
    val kind: RecipeBlockKind,
    val bounds: NormalizedRect
)

data class CapturedRecipeLine(
    val text: String,
    val kind: RecipeBlockKind
)

object LiveRecipeTextClassifier {
    val DEFAULT_SCAN_VIEWPORT_REGION = NormalizedRect(
        left = 0.08f,
        top = 0.16f,
        right = 0.92f,
        bottom = 0.62f
    )

    private val INGREDIENT_HEADER_RE = Regex(
        """^(ingredients?|what you(?:'|’)?ll need|shopping list|for the .+)[:\s]*$""",
        RegexOption.IGNORE_CASE
    )
    private val METHOD_HEADER_RE = Regex(
        """^(method|instructions?|directions?|steps?|preparation|how to make it)[:\s]*$""",
        RegexOption.IGNORE_CASE
    )
    private val QUANTITY_UNIT_RE = Regex(
        """(?:^|\s)(?:\d+(?:\s+\d+/\d+|/\d+|\.\d+)?|[¼½¾⅓⅔⅛⅜⅝⅞⅕])\s*(?:g|kg|mg|ml|l|oz|lb|lbs|cup|cups|tbsp|tbs|tsp|teaspoons?|tablespoons?|cloves?|pinch(?:es)?|slices?|tin|tins|can|cans|sheet|sheets|sprigs?|bunch(?:es)?|stalks?|sticks?|handfuls?|pods?|eggs?|yolks?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val LEADING_AMOUNT_RE = Regex(
        """^(?:[•\-*·]\s*)?(?:\d+(?:\s+\d+/\d+|/\d+|\.\d+)?|[¼½¾⅓⅔⅛⅜⅝⅞⅕])\s+[a-zA-Z]"""
    )
    private val NUMBERED_STEP_RE = Regex(
        """^\s*(?:step\s+)?\d+[.)]\s+\S+""",
        RegexOption.IGNORE_CASE
    )
    private val COOKING_VERB_RE = Regex(
        """\b(?:preheat|bake|whisk|fold|simmer|stir|mix|roast|boil|chop|slice|melt|pour|heat|cool|serve|toss|knead|chill|spread|cook|fry|saute|sauté|drizzle|brush|roll|whip|beat|season|drain|combine|place|transfer|rub|dust|glaze|proof|blind-bake|refrigerate|pan-fry|swirl|minutes?|mins?|°c|°f|oven|saucepan|skillet|tray)\b""",
        RegexOption.IGNORE_CASE
    )
    private val PUNCTUATION_NOISE_RE = Regex("""[^a-z0-9]+""")

    fun classifyFrame(
        rawLines: List<RawOcrLine>,
        imageWidth: Int,
        imageHeight: Int,
        scanRegion: NormalizedRect? = null
    ): List<DetectedRecipeBlock> {
        if (rawLines.isEmpty() || imageWidth <= 0 || imageHeight <= 0) {
            return emptyList()
        }

        val sorted = rawLines
            .map { line ->
                line.copy(text = line.text.trim().replace(Regex("""\s+"""), " "))
            }
            .filter { it.text.length >= 2 }
            .sortedWith(compareBy<RawOcrLine> { it.top }.thenBy { it.left })

        var activeSection: RecipeBlockKind? = null
        var titleAssigned = false
        val results = mutableListOf<DetectedRecipeBlock>()

        for (line in sorted) {
            val text = line.text
            val bounds = NormalizedRect(
                left = (line.left.toFloat() / imageWidth.toFloat()).coerceIn(0f, 1f),
                top = (line.top.toFloat() / imageHeight.toFloat()).coerceIn(0f, 1f),
                right = (line.right.toFloat() / imageWidth.toFloat()).coerceIn(0f, 1f),
                bottom = (line.bottom.toFloat() / imageHeight.toFloat()).coerceIn(0f, 1f)
            )
            if (scanRegion != null && !scanRegion.containsCenterOf(bounds)) {
                continue
            }

            when {
                INGREDIENT_HEADER_RE.matches(text) -> {
                    activeSection = RecipeBlockKind.INGREDIENT
                    results.add(DetectedRecipeBlock(text, RecipeBlockKind.OTHER, bounds))
                }
                METHOD_HEADER_RE.matches(text) -> {
                    activeSection = RecipeBlockKind.METHOD
                    results.add(DetectedRecipeBlock(text, RecipeBlockKind.OTHER, bounds))
                }
                else -> {
                    val relativeTop = if (scanRegion != null && scanRegion.height > 0.01f) {
                        ((bounds.top - scanRegion.top) / scanRegion.height).coerceIn(0f, 1f)
                    } else {
                        bounds.top
                    }
                    val kind = classifyLine(
                        text = text,
                        activeSection = activeSection,
                        canBeTitle = !titleAssigned && relativeTop < 0.34f
                    )
                    if (kind == RecipeBlockKind.TITLE) {
                        titleAssigned = true
                    }
                    results.add(DetectedRecipeBlock(text, kind, bounds))
                }
            }
        }

        return results
    }

    private fun classifyLine(
        text: String,
        activeSection: RecipeBlockKind?,
        canBeTitle: Boolean
    ): RecipeBlockKind {
        val wordCount = text.split(' ').size
        val hasCookingVerb = COOKING_VERB_RE.containsMatchIn(text)
        val hasQuantityUnit = QUANTITY_UNIT_RE.containsMatchIn(text)
        val hasLeadingAmount = LEADING_AMOUNT_RE.containsMatchIn(text)
        val isNumberedStep = NUMBERED_STEP_RE.containsMatchIn(text)

        if (isNumberedStep && (wordCount >= 4 || hasCookingVerb)) {
            return RecipeBlockKind.METHOD
        }
        if ((hasQuantityUnit || hasLeadingAmount || text.contains("to taste", ignoreCase = true)) &&
            wordCount <= 12 &&
            !text.endsWith('.')
        ) {
            return RecipeBlockKind.INGREDIENT
        }
        if (hasCookingVerb && wordCount >= 5) {
            return RecipeBlockKind.METHOD
        }
        if (activeSection == RecipeBlockKind.INGREDIENT && wordCount <= 9 && !text.endsWith('.')) {
            return RecipeBlockKind.INGREDIENT
        }
        if (activeSection == RecipeBlockKind.METHOD && wordCount >= 4) {
            return RecipeBlockKind.METHOD
        }
        if (canBeTitle &&
            wordCount in 1..8 &&
            text.length >= 3 &&
            !hasQuantityUnit &&
            !hasLeadingAmount &&
            !text.endsWith('.')
        ) {
            return RecipeBlockKind.TITLE
        }
        return RecipeBlockKind.OTHER
    }

    fun mapNormalizedRectToViewport(
        rect: NormalizedRect,
        uprightImageWidth: Int,
        uprightImageHeight: Int,
        viewWidth: Float,
        viewHeight: Float
    ): ViewportRect {
        if (uprightImageWidth <= 0 || uprightImageHeight <= 0 || viewWidth <= 0f || viewHeight <= 0f) {
            return ViewportRect(0f, 0f, 0f, 0f)
        }
        val scale = max(viewWidth / uprightImageWidth.toFloat(), viewHeight / uprightImageHeight.toFloat())
        val scaledWidth = uprightImageWidth * scale
        val scaledHeight = uprightImageHeight * scale
        val offsetX = (viewWidth - scaledWidth) / 2f
        val offsetY = (viewHeight - scaledHeight) / 2f
        return ViewportRect(
            left = (rect.left * scaledWidth + offsetX).coerceIn(0f, viewWidth),
            top = (rect.top * scaledHeight + offsetY).coerceIn(0f, viewHeight),
            right = (rect.right * scaledWidth + offsetX).coerceIn(0f, viewWidth),
            bottom = (rect.bottom * scaledHeight + offsetY).coerceIn(0f, viewHeight)
        )
    }

    fun mapViewportRegionToImageRegion(
        viewportRegion: NormalizedRect,
        uprightImageWidth: Int,
        uprightImageHeight: Int,
        viewWidth: Float,
        viewHeight: Float
    ): NormalizedRect {
        if (uprightImageWidth <= 0 || uprightImageHeight <= 0 || viewWidth <= 0f || viewHeight <= 0f) {
            return viewportRegion
        }
        val scale = max(viewWidth / uprightImageWidth.toFloat(), viewHeight / uprightImageHeight.toFloat())
        val scaledWidth = uprightImageWidth * scale
        val scaledHeight = uprightImageHeight * scale
        val offsetX = (viewWidth - scaledWidth) / 2f
        val offsetY = (viewHeight - scaledHeight) / 2f
        return NormalizedRect(
            left = ((viewportRegion.left * viewWidth - offsetX) / scaledWidth).coerceIn(0f, 1f),
            top = ((viewportRegion.top * viewHeight - offsetY) / scaledHeight).coerceIn(0f, 1f),
            right = ((viewportRegion.right * viewWidth - offsetX) / scaledWidth).coerceIn(0f, 1f),
            bottom = ((viewportRegion.bottom * viewHeight - offsetY) / scaledHeight).coerceIn(0f, 1f)
        )
    }

    fun mergeContinuousLines(
        existing: List<CapturedRecipeLine>,
        frameBlocks: List<DetectedRecipeBlock>
    ): List<CapturedRecipeLine> {
        val merged = existing.toMutableList()
        val seenKeys = existing.mapTo(linkedSetOf()) { dedupeKey(it.text) }
        for (block in frameBlocks) {
            if (block.kind == RecipeBlockKind.OTHER) continue
            val key = dedupeKey(block.text)
            if (key.length >= 3 && seenKeys.add(key)) {
                merged.add(CapturedRecipeLine(block.text, block.kind))
            }
        }
        return merged
    }

    fun buildFormattedScanText(lines: List<CapturedRecipeLine>): String {
        if (lines.isEmpty()) return ""
        val titles = lines.filter { it.kind == RecipeBlockKind.TITLE }.map { it.text }
        val ingredients = lines.filter { it.kind == RecipeBlockKind.INGREDIENT }.map { it.text }
        val methods = lines.filter { it.kind == RecipeBlockKind.METHOD }.map { it.text }

        val sb = StringBuilder()
        if (titles.isNotEmpty()) {
            sb.appendLine("Title:")
            titles.forEach { sb.appendLine(it) }
            sb.appendLine()
        }
        if (ingredients.isNotEmpty()) {
            sb.appendLine("Ingredients:")
            ingredients.forEach { sb.appendLine("- $it") }
            sb.appendLine()
        }
        if (methods.isNotEmpty()) {
            sb.appendLine("Method:")
            methods.forEach { sb.appendLine(it) }
        }
        return sb.toString().trim()
    }

    private fun dedupeKey(text: String): String {
        return PUNCTUATION_NOISE_RE.replace(text.lowercase(Locale.ROOT), " ").trim()
    }
}
