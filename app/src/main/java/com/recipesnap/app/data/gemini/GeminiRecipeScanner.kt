package com.recipesnap.app.data.gemini

import com.recipesnap.app.data.model.Ingredient
import com.recipesnap.app.data.model.RecipeDraft
import com.recipesnap.app.data.scanner.BatchRecipeImport
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class ImagePageInput(
    val base64Image: String,
    val mimeType: String,
    val sourceImagePath: String? = null,
)

interface RecipeScanner {
    suspend fun scanRecipeImage(
        base64Image: String,
        mimeType: String,
        apiKey: String,
        model: String,
        sourceImagePath: String? = null
    ): ScanResult

    suspend fun scanRecipeImageWithOptions(
        base64Image: String,
        mimeType: String,
        apiKey: String,
        model: String,
        sourceImagePath: String? = null,
        preferHandwriting: Boolean = false,
    ): ScanResult = scanRecipeImage(
        base64Image = base64Image,
        mimeType = mimeType,
        apiKey = apiKey,
        model = model,
        sourceImagePath = sourceImagePath,
    )

    suspend fun scanRecipeImages(
        pages: List<ImagePageInput>,
        apiKey: String,
        model: String,
        preferHandwriting: Boolean = false,
    ): ScanResult {
        val first = pages.firstOrNull()
            ?: return ScanResult.Error("No scanned pages were found.")
        return scanRecipeImageWithOptions(
            base64Image = first.base64Image,
            mimeType = first.mimeType,
            apiKey = apiKey,
            model = model,
            sourceImagePath = first.sourceImagePath,
            preferHandwriting = preferHandwriting,
        )
    }

    suspend fun scanRecipeDocument(
        base64Document: String,
        mimeType: String,
        apiKey: String,
        model: String,
        sourceLabel: String = "Document"
    ): ScanResult

    suspend fun scanRecipeText(
        textContent: String,
        apiKey: String,
        model: String,
        sourceLabel: String = "Document"
    ): ScanResult
}

sealed class ScanResult {
    data class Success(val draft: RecipeDraft) : ScanResult()
    data class MultipleSuccess(val batch: BatchRecipeImport) : ScanResult()
    data class NotARecipe(val reason: String) : ScanResult()
    data class Error(val message: String) : ScanResult()
}

@Serializable
data class ScannedIngredient(
    val quantity: String = "",
    val name: String = ""
)

@Serializable
data class ScannedRecipePayload(
    @SerialName("is_recipe")
    val isRecipe: Boolean = true,
    @SerialName("rejection_reason")
    val rejectionReason: String? = null,
    val title: String = "",
    val description: String = "",
    val servings: String = "",
    @SerialName("prep_time_minutes")
    val prepTimeMinutes: Int? = null,
    @SerialName("cook_time_minutes")
    val cookTimeMinutes: Int? = null,
    val category: String = "",
    val ingredients: List<ScannedIngredient> = emptyList(),
    val steps: List<String> = emptyList(),
    val notes: String = ""
)

class GeminiRecipeScanner(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val interactionsEndpoint: String = DEFAULT_INTERACTIONS_ENDPOINT,
    private val json: Json = defaultJson()
) : RecipeScanner {

    override suspend fun scanRecipeImage(
        base64Image: String,
        mimeType: String,
        apiKey: String,
        model: String,
        sourceImagePath: String?
    ): ScanResult {
        val inputParts = buildJsonArray {
            add(
                buildJsonObject {
                    put("type", "text")
                    put(
                        "text",
                        "Extract the recipe from this image (including handwritten notes, cursive, recipe cards, or printed pages) into the required JSON structure. Preserve exact ingredient quantities and units. A method is optional: if only ingredients or ratios are written with no method, still set is_recipe to true and return an empty steps array."
                    )
                }
            )
            add(
                buildJsonObject {
                    put("type", "image")
                    put("data", base64Image)
                    put("mime_type", mimeType)
                }
            )
        }
        return executeScan(inputParts, apiKey, model, sourceImagePath)
    }

    override suspend fun scanRecipeDocument(
        base64Document: String,
        mimeType: String,
        apiKey: String,
        model: String,
        sourceLabel: String
    ): ScanResult {
        val inputParts = buildJsonArray {
            add(
                buildJsonObject {
                    put("type", "document")
                    put("data", base64Document)
                    put("mime_type", mimeType)
                }
            )
            add(
                buildJsonObject {
                    put("type", "text")
                    put(
                        "text",
                        "Extract the recipe from this document into the required JSON structure. Preserve exact ingredient quantities and units. If no method is written, leave steps empty and still set is_recipe to true."
                    )
                }
            )
        }
        return executeScan(inputParts, apiKey, model, sourceImagePath = null)
    }

    override suspend fun scanRecipeText(
        textContent: String,
        apiKey: String,
        model: String,
        sourceLabel: String
    ): ScanResult {
        val inputParts = buildJsonArray {
            add(
                buildJsonObject {
                    put("type", "text")
                    put(
                        "text",
                        "Extract the recipe from the following text into the required JSON structure. Preserve exact ingredient quantities and units. If no method is written, leave steps empty and still set is_recipe to true.\n\n$textContent"
                    )
                }
            )
        }
        return executeScan(inputParts, apiKey, model, sourceImagePath = null)
    }

    private suspend fun executeScan(
        inputParts: JsonArray,
        apiKey: String,
        model: String,
        sourceImagePath: String?
    ): ScanResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext ScanResult.Error(
                "No Gemini API key configured. Add GEMINI_API_KEY in Settings or local.properties."
            )
        }

        val payloadJson = buildRequestBody(model, inputParts).toString()
        val request = Request.Builder()
            .url(interactionsEndpoint)
            .header("x-goog-api-key", apiKey.trim())
            .header("Content-Type", "application/json")
            .post(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext ScanResult.Error(formatHttpError(response.code, rawBody))
                }
                val outputText = extractOutputText(rawBody)
                    ?: return@withContext ScanResult.Error(
                        "Gemini returned an empty response. Please try again with a clearer photo or file."
                    )
                parseRecipePayload(outputText, sourceImagePath)
            }
        } catch (e: IOException) {
            ScanResult.Error(
                "Network error while contacting Gemini: ${e.localizedMessage ?: "check your connection"}"
            )
        } catch (e: Exception) {
            ScanResult.Error(
                "Failed to scan recipe: ${e.localizedMessage ?: "unexpected error"}"
            )
        }
    }

    internal fun buildRequestBody(model: String, inputParts: JsonArray): JsonObject {
        return buildJsonObject {
            put("model", model)
            put("store", false)
            put("system_instruction", SYSTEM_INSTRUCTION)
            put("input", inputParts)
            put(
                "response_format",
                buildJsonObject {
                    put("type", "text")
                    put("mime_type", "application/json")
                    put("schema", RECIPE_JSON_SCHEMA)
                }
            )
        }
    }

    internal fun extractOutputText(rawResponseJson: String): String? {
        val root = runCatching { json.parseToJsonElement(rawResponseJson).jsonObject }.getOrNull()
            ?: return null
        val status = root["status"]?.jsonPrimitive?.contentOrNull
        if (status == "failed" || status == "cancelled") {
            return null
        }

        val steps = root["steps"] as? JsonArray ?: return null
        val trailingModelOutputs = mutableListOf<JsonObject>()
        for (i in steps.lastIndex downTo 0) {
            val step = steps[i] as? JsonObject ?: continue
            val type = step["type"]?.jsonPrimitive?.contentOrNull
            if (type == "model_output") {
                trailingModelOutputs.add(0, step)
            } else if (trailingModelOutputs.isNotEmpty()) {
                break
            }
        }

        val textBuilder = StringBuilder()
        for (step in trailingModelOutputs) {
            val contents = step["content"] as? JsonArray ?: continue
            for (item in contents) {
                val part = item as? JsonObject ?: continue
                if (part["type"]?.jsonPrimitive?.contentOrNull == "text") {
                    part["text"]?.jsonPrimitive?.contentOrNull?.let { textBuilder.append(it) }
                }
            }
        }
        return textBuilder.toString().trim().takeIf { it.isNotEmpty() }
    }

    internal fun parseRecipePayload(outputText: String, sourceImagePath: String?): ScanResult {
        val cleanedJson = stripMarkdownCodeFences(outputText)
        val decoded = runCatching {
            json.decodeFromString(ScannedRecipePayload.serializer(), cleanedJson)
        }
        decoded.exceptionOrNull()?.let { err ->
            return ScanResult.Error(
                "Could not parse recipe data from Gemini (${err.localizedMessage ?: "invalid JSON"}). Try scanning again."
            )
        }

        val payload = decoded.getOrThrow()
        if (!payload.isRecipe) {
            val reason = payload.rejectionReason?.takeUnless { it.isBlank() }
                ?: "This file doesn't look like a recipe. Try a cookbook photo, PDF, or text recipe."
            return ScanResult.NotARecipe(reason)
        }

        val ingredients = payload.ingredients
            .map { Ingredient(quantity = it.quantity.trim(), name = it.name.trim()) }
            .filter { it.name.isNotEmpty() || it.quantity.isNotEmpty() }
        val steps = payload.steps
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val draft = RecipeDraft(
            title = payload.title.trim(),
            description = payload.description.trim(),
            servings = payload.servings.trim(),
            prepTimeMinutes = payload.prepTimeMinutes?.takeIf { it > 0 }?.toString().orEmpty(),
            cookTimeMinutes = payload.cookTimeMinutes?.takeIf { it > 0 }?.toString().orEmpty(),
            category = payload.category.trim(),
            ingredients = ingredients,
            steps = steps,
            notes = payload.notes.trim(),
            sourceImagePath = sourceImagePath
        )
        return ScanResult.Success(draft)
    }

    private fun stripMarkdownCodeFences(text: String): String {
        val trimmed = text.trim()
        if (!trimmed.startsWith("```")) return trimmed
        return trimmed
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
    }

    private fun formatHttpError(code: Int, rawBody: String): String {
        val apiMessage = runCatching {
            json.parseToJsonElement(rawBody).jsonObject["error"]
                ?.jsonObject
                ?.get("message")
                ?.jsonPrimitive
                ?.contentOrNull
        }.getOrNull()

        return when (code) {
            400 -> apiMessage ?: "Gemini could not process this request (HTTP 400). Try another file."
            401, 403 -> "Invalid or unauthorized Gemini API key (HTTP $code). Check your key in Settings."
            429 -> "Gemini API rate limit reached (HTTP 429). Please wait a moment and try again."
            else -> apiMessage?.let { "Gemini error (HTTP $code): $it" }
                ?: "Gemini API returned HTTP $code. Please try again."
        }
    }

    companion object {
        const val DEFAULT_INTERACTIONS_ENDPOINT =
            "https://generativelanguage.googleapis.com/v1/interactions"

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private const val SYSTEM_INSTRUCTION =
            "You are an expert culinary OCR and recipe structuring assistant. Given an image, screenshot, PDF, document, or text of a recipe (including handwritten notes, cursive, chef notebooks, recipe cards, cookbook pages, Instagram/social screenshots, magazine clippings, or exported files), accurately transcribe and sort the recipe into the provided JSON schema. Always separate numeric amounts and units into each ingredient's `quantity` (e.g. '250 g', '1 1/2 cups') and the ingredient description into `name` so the app can scale recipes cleanly. Fix obvious handwriting or OCR quirks while staying faithful to the original measurements. Combine multi-column text in the correct reading order. Do not number the step strings (the app renders step numbers automatically). A method is completely optional: if the input only contains a dish name and ingredients (or baker's ratios/formula) with no written method or steps, STILL set is_recipe to true and return an empty `steps` array ([]). Only set is_recipe to false if the input has no recognizable recipe, ingredients, or food preparation content at all."

        val RECIPE_JSON_SCHEMA: JsonObject = buildJsonObject {
            put("type", "object")
            put(
                "properties",
                buildJsonObject {
                    put(
                        "is_recipe",
                        buildJsonObject {
                            put("type", "boolean")
                            put(
                                "description",
                                "True if the input contains a recipe or ingredient list (even without a method); false otherwise."
                            )
                        }
                    )
                    put(
                        "rejection_reason",
                        buildJsonObject {
                            put("type", "string")
                            put(
                                "description",
                                "Brief explanation if is_recipe is false; empty string otherwise."
                            )
                        }
                    )
                    put(
                        "title",
                        buildJsonObject {
                            put("type", "string")
                            put("description", "The dish or recipe title.")
                        }
                    )
                    put(
                        "description",
                        buildJsonObject {
                            put("type", "string")
                            put("description", "Short 1-2 sentence summary of the dish.")
                        }
                    )
                    put(
                        "servings",
                        buildJsonObject {
                            put("type", "string")
                            put("description", "Yield or servings, e.g. '4 servings' or '24 cookies'.")
                        }
                    )
                    put(
                        "prep_time_minutes",
                        buildJsonObject {
                            put("type", "integer")
                            put("description", "Preparation time in minutes, or 0 if not mentioned.")
                        }
                    )
                    put(
                        "cook_time_minutes",
                        buildJsonObject {
                            put("type", "integer")
                            put("description", "Cooking or baking time in minutes, or 0 if not mentioned.")
                        }
                    )
                    put(
                        "category",
                        buildJsonObject {
                            put("type", "string")
                            put(
                                "description",
                                "Short category label like Pastry, Breakfast, Dinner, Dessert, Pasta, Baking, or Soup."
                            )
                        }
                    )
                    put(
                        "ingredients",
                        buildJsonObject {
                            put("type", "array")
                            put(
                                "items",
                                buildJsonObject {
                                    put("type", "object")
                                    put(
                                        "properties",
                                        buildJsonObject {
                                            put(
                                                "quantity",
                                                buildJsonObject {
                                                    put("type", "string")
                                                    put(
                                                        "description",
                                                        "Amount and unit, e.g. '2 1/4 cups' or '1 tbsp'."
                                                    )
                                                }
                                            )
                                            put(
                                                "name",
                                                buildJsonObject {
                                                    put("type", "string")
                                                    put(
                                                        "description",
                                                        "Ingredient name and preparation, e.g. 'unsalted butter, softened'."
                                                    )
                                                }
                                            )
                                        }
                                    )
                                    put(
                                        "required",
                                        buildJsonArray {
                                            add(JsonPrimitive("quantity"))
                                            add(JsonPrimitive("name"))
                                        }
                                    )
                                }
                            )
                        }
                    )
                    put(
                        "steps",
                        buildJsonObject {
                            put("type", "array")
                            put(
                                "items",
                                buildJsonObject {
                                    put("type", "string")
                                    put(
                                        "description",
                                        "Optional preparation or cooking step without leading numbering. Return [] if no method is present."
                                    )
                                }
                            )
                        }
                    )
                    put(
                        "notes",
                        buildJsonObject {
                            put("type", "string")
                            put(
                                "description",
                                "Optional tips, storage instructions, or chef notes from the recipe."
                            )
                        }
                    )
                }
            )
            put(
                "required",
                buildJsonArray {
                    add(JsonPrimitive("is_recipe"))
                    add(JsonPrimitive("title"))
                    add(JsonPrimitive("ingredients"))
                }
            )
        }

        fun defaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(90, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .build()
        }

        fun defaultJson(): Json {
            return Json {
                ignoreUnknownKeys = true
                isLenient = true
                coerceInputValues = true
            }
        }
    }
}
