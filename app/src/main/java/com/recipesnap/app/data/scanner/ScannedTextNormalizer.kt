package com.recipesnap.app.data.scanner

import com.recipesnap.app.data.gemini.ScanResult
import com.recipesnap.app.data.model.Ingredient
import com.recipesnap.app.data.model.RecipeDraft
import java.util.Locale

/**
 * Normalizes scanned ALL-CAPS recipe text (titles, ingredients, units, steps, notes)
 * to lowercase by default while preserving temperature symbols (°C / °F) and leaving
 * normal mixed-case text untouched.
 */
object ScannedTextNormalizer {

    // Matches uppercase words of 2+ letters (e.g. "FLOUR", "PREHEAT", "TBSP", "OZ", "ML", "GARLIC")
    private val ALL_CAPS_WORD_RE = Regex("""\b\p{Lu}{2,}\b""")

    // Matches single-letter uppercase metric units directly after digits (e.g. "200G", "1L", "200 G")
    private val UPPER_UNIT_AFTER_DIGIT_RE = Regex("""(\d\s*)(G|L|KG|ML|MG|OZ|LB|LBS|TBSP|TSP)\b""")

    // Restores uppercase C/F after a degree sign (e.g. "180°c" -> "180°C")
    private val DEGREE_TEMP_RE = Regex("""(°\s*)([cf])\b""")

    fun normalizeCapitalsToLowercase(text: String): String {
        if (text.isBlank()) return text

        var letterCount = 0
        var upperCount = 0
        for (ch in text) {
            if (ch.isLetter()) {
                letterCount++
                if (ch.isUpperCase()) upperCount++
            }
        }

        val normalized = if (letterCount >= 2 && upperCount.toFloat() / letterCount.toFloat() >= 0.75f) {
            text.lowercase(Locale.ROOT)
        } else {
            var updated = UPPER_UNIT_AFTER_DIGIT_RE.replace(text) { m ->
                m.groupValues[1] + m.groupValues[2].lowercase(Locale.ROOT)
            }
            updated = ALL_CAPS_WORD_RE.replace(updated) { m ->
                m.value.lowercase(Locale.ROOT)
            }
            updated
        }

        return DEGREE_TEMP_RE.replace(normalized) { m ->
            m.groupValues[1] + m.groupValues[2].uppercase(Locale.ROOT)
        }
    }

    fun normalizeDraft(draft: RecipeDraft): RecipeDraft {
        return draft.copy(
            title = normalizeCapitalsToLowercase(draft.title),
            description = normalizeCapitalsToLowercase(draft.description),
            servings = normalizeCapitalsToLowercase(draft.servings),
            ingredients = draft.ingredients.map { ing ->
                Ingredient(
                    quantity = normalizeCapitalsToLowercase(ing.quantity),
                    name = normalizeCapitalsToLowercase(ing.name),
                )
            },
            steps = draft.steps.map { normalizeCapitalsToLowercase(it) },
            notes = normalizeCapitalsToLowercase(draft.notes),
        )
    }

    fun normalizeScanResult(result: ScanResult): ScanResult {
        return when (result) {
            is ScanResult.Success -> ScanResult.Success(normalizeDraft(result.draft))
            is ScanResult.MultipleSuccess -> ScanResult.MultipleSuccess(
                result.batch.copy(
                    drafts = result.batch.drafts.map { normalizeDraft(it) },
                )
            )
            is ScanResult.NotARecipe -> result
            is ScanResult.Error -> result
        }
    }
}
